package rs.ac.uns.sep.team15.parkingsystem.notification.model;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;

@Entity
@Table(name = "session_reminders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SessionReminder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false, updatable = false)
    private ParkingSession session;

    @Column(name = "end_time_snapshot", nullable = false, updatable = false)
    private Instant endTimeSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SessionReminderStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "due_at", nullable = false, updatable = false)
    private Instant dueAt;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_error", length = 100)
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Version
    private long version;

    public static SessionReminder create(ParkingSession session, Instant endTime, Instant dueAt, Instant now) {
        SessionReminder reminder = new SessionReminder();
        reminder.session = session;
        reminder.endTimeSnapshot = endTime;
        reminder.status = SessionReminderStatus.PENDING;
        reminder.dueAt = dueAt;
        reminder.nextAttemptAt = dueAt;
        reminder.createdAt = now;
        return reminder;
    }

    public void lease(Instant now, Duration leaseDuration) {
        requirePending();
        nextAttemptAt = now.plus(leaseDuration);
    }

    public void sent(Instant now) {
        requirePending();
        status = SessionReminderStatus.SENT;
        sentAt = now;
        lastError = null;
    }

    public void stale() {
        requirePending();
        status = SessionReminderStatus.STALE;
        lastError = null;
    }

    public void retry(Instant nextAttemptAt, String error) {
        requirePending();
        attempts++;
        this.nextAttemptAt = nextAttemptAt;
        lastError = error == null ? null : error.substring(0, Math.min(error.length(), 100));
    }

    private void requirePending() {
        if (status != SessionReminderStatus.PENDING) {
            throw new IllegalStateException("Session reminder " + id + " is already " + status);
        }
    }
}