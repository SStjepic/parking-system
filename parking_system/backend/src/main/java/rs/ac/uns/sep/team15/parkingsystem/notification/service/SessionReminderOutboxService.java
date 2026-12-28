package rs.ac.uns.sep.team15.parkingsystem.notification.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import rs.ac.uns.sep.team15.parkingsystem.notification.model.SessionReminder;
import rs.ac.uns.sep.team15.parkingsystem.notification.model.SessionReminderStatus;
import rs.ac.uns.sep.team15.parkingsystem.notification.repository.SessionReminderRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;
import rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingSessionRepository;

@Service
public class SessionReminderOutboxService {

    private static final Duration LEASE = Duration.ofMinutes(2);
    private static final Duration INITIAL_BACKOFF = Duration.ofSeconds(10);
    private static final Duration MAX_BACKOFF = Duration.ofHours(1);

    private final SessionReminderRepository reminders;
    private final ParkingSessionRepository sessions;
    private final Clock clock;
    private final Duration reminderInterval;

    public SessionReminderOutboxService(SessionReminderRepository reminders, ParkingSessionRepository sessions,
                                        Clock clock,
                                        @Value("${app.notifications.reminder-interval:PT5M}") Duration reminderInterval) {
        if (reminderInterval.isZero() || reminderInterval.isNegative()) {
            throw new IllegalArgumentException("app.notifications.reminder-interval must be positive");
        }
        this.reminders = reminders;
        this.sessions = sessions;
        this.clock = clock;
        this.reminderInterval = reminderInterval;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(ParkingSession session, Instant now) {
        if (session.getStatus() != SessionStatus.ACTIVE || session.getEndTime() == null
                || !session.getEndTime().isAfter(now)) {
            return;
        }
        Instant endTime = session.getEndTime();
        if (!reminders.existsBySessionIdAndEndTimeSnapshot(session.getId(), endTime)) {
            reminders.save(SessionReminder.create(session, endTime, endTime.minus(reminderInterval), now));
        }
    }

    @Transactional
    public List<ReminderJob> claimBatch(int size) {
        Instant now = clock.instant();
        List<UUID> ids = reminders.findDueIds(SessionReminderStatus.PENDING, now, PageRequest.of(0, size));
        if (ids.isEmpty()) {
            return List.of();
        }

        List<SessionReminder> due = reminders.lockDue(ids, SessionReminderStatus.PENDING, now);
        Map<UUID, ParkingSession> sessionsById = sessions.findAllWithReminderDetails(
                        due.stream().map(reminder -> reminder.getSession().getId()).distinct().toList())
                .stream().collect(Collectors.toMap(ParkingSession::getId, Function.identity()));
        List<ReminderJob> jobs = new ArrayList<>();
        for (SessionReminder reminder : due) {
            reminder.lease(now, LEASE);
            ParkingSession session = sessionsById.get(reminder.getSession().getId());
            jobs.add(new ReminderJob(reminder.getId(), session.getId(), reminder.getEndTimeSnapshot(),
                    session.getUser().getEmail(), session.getZone().getName(), session.getVehicle().getLicensePlate()));
        }
        return jobs;
    }

    @Transactional(readOnly = true)
    public boolean isCurrent(ReminderJob job) {
        boolean pending = reminders.findById(job.reminderId())
                .filter(reminder -> reminder.getStatus() == SessionReminderStatus.PENDING
                        && reminder.getEndTimeSnapshot().equals(job.endTime()))
                .isPresent();
        if (!pending) {
            return false;
        }
        Instant now = clock.instant();
        return sessions.findById(job.sessionId())
                .filter(session -> session.getStatus() == SessionStatus.ACTIVE
                        && job.endTime().equals(session.getEndTime()) && session.getEndTime().isAfter(now))
                .isPresent();
    }

    @Transactional
    public void markSent(UUID id) {
        reminders.findById(id).filter(reminder -> reminder.getStatus() == SessionReminderStatus.PENDING)
                .ifPresent(reminder -> reminder.sent(clock.instant()));
    }

    @Transactional
    public void markStale(UUID id) {
        reminders.findById(id).filter(reminder -> reminder.getStatus() == SessionReminderStatus.PENDING)
                .ifPresent(SessionReminder::stale);
    }

    @Transactional
    public void retry(UUID id, String safeError) {
        reminders.findById(id).filter(reminder -> reminder.getStatus() == SessionReminderStatus.PENDING)
                .ifPresent(reminder -> {
                    Duration delay = INITIAL_BACKOFF.multipliedBy(1L << Math.min(reminder.getAttempts(), 8));
                    if (delay.compareTo(MAX_BACKOFF) > 0) {
                        delay = MAX_BACKOFF;
                    }
                    reminder.retry(clock.instant().plus(delay), safeError);
                });
    }
}