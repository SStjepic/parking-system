package rs.ac.uns.sep.team15.parkingsystem.notification.job;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.parkingsystem.notification.model.SessionReminder;
import rs.ac.uns.sep.team15.parkingsystem.notification.model.SessionReminderStatus;
import rs.ac.uns.sep.team15.parkingsystem.notification.repository.SessionReminderRepository;
import rs.ac.uns.sep.team15.parkingsystem.notification.service.SessionReminderOutboxService;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingSessionRepository;
import rs.ac.uns.sep.team15.parkingsystem.support.MutableClock;
import rs.ac.uns.sep.team15.parkingsystem.support.TestClockConfig;
import rs.ac.uns.sep.team15.parkingsystem.support.TestSessions;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers.TestUser;
import rs.ac.uns.sep.team15.parkingsystem.support.TestVehicles;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.VehicleRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class SessionReminderJobsTests {

    private static final Instant START = Instant.parse("2027-01-18T16:30:00Z");
    private static final UUID GREEN = UUID.fromString("a0000000-0000-4000-8000-000000000003");

    @Autowired
    private SessionReminderJobs jobs;

    @Autowired
    private SessionReminderOutboxService outbox;

    @Autowired
    private SessionReminderRepository reminders;

    @Autowired
    private ParkingSessionRepository sessions;

    @Autowired
    private MutableClock clock;

    @Autowired
    private UserRepository users;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private JavaMailSender mailSender;

    private TransactionTemplate transactions;
    private TestUser alice;
    private UUID vehicleId;

    @BeforeEach
    void setUp() {
        TestSessions.deleteAll(jdbc);
        clock.set(START);
        transactions = new TransactionTemplate(transactionManager);
        alice = TestUsers.create(users);
        vehicleId = TestVehicles.create(vehicles, alice.id());
    }

    @AfterEach
    void tearDown() {
        TestSessions.deleteAll(jdbc);
    }

    @Test
    void schedulesFiveMinutesBeforeEndAndSendsOnlyOnce() {
        Instant endTime = START.plus(Duration.ofHours(1));
        UUID sessionId = activeSession(endTime);
        enqueue(sessionId);
        SessionReminder reminder = reminder(sessionId, endTime);
        Instant dueAt = endTime.minus(Duration.ofMinutes(5));
        assertThat(reminder.getDueAt()).isEqualTo(dueAt);

        clock.set(dueAt);
        jobs.sendDueReminders();
        jobs.sendDueReminders();

        assertThat(reminder(sessionId, endTime).getStatus()).isEqualTo(SessionReminderStatus.SENT);
        assertThat(reminder(sessionId, endTime).getSentAt()).isEqualTo(dueAt);
        org.mockito.ArgumentCaptor<SimpleMailMessage> message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, times(1)).send(message.capture());
        assertThat(message.getValue().getTo()).containsExactly(alice.email());
        assertThat(message.getValue().getText()).contains("Zelena zona", vehiclePlate(),
                "http://localhost:5172/sessions/" + sessionId);
    }

    @Test
    void marksReminderStaleWhenExtensionChangesEndTime() {
        Instant oldEndTime = START.plus(Duration.ofHours(1));
        Instant newEndTime = oldEndTime.plus(Duration.ofHours(1));
        UUID sessionId = activeSession(oldEndTime);
        enqueue(sessionId);

        jdbc.update("update parking_sessions set end_time = ? where id = ?",
                newEndTime.atOffset(ZoneOffset.UTC), sessionId);
        enqueue(sessionId);

        clock.set(oldEndTime.minus(Duration.ofMinutes(5)));
        jobs.sendDueReminders();
        assertThat(reminder(sessionId, oldEndTime).getStatus()).isEqualTo(SessionReminderStatus.STALE);
        verifyNoInteractions(mailSender);

        clock.set(newEndTime.minus(Duration.ofMinutes(5)));
        jobs.sendDueReminders();
        assertThat(reminder(sessionId, newEndTime).getStatus()).isEqualTo(SessionReminderStatus.SENT);
        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
    }

    @Test
    void retriesSmtpFailureWithoutPersistingProviderErrorAndDeduplicatesAfterSuccess() {
        Instant endTime = START.plus(Duration.ofMinutes(5));
        UUID sessionId = activeSession(endTime);
        enqueue(sessionId);
        doThrow(new MailSendException("provider response with private recipient data"))
                .doNothing().when(mailSender).send(any(SimpleMailMessage.class));

        jobs.sendDueReminders();
        SessionReminder failedAttempt = reminder(sessionId, endTime);
        assertThat(failedAttempt.getStatus()).isEqualTo(SessionReminderStatus.PENDING);
        assertThat(failedAttempt.getAttempts()).isEqualTo(1);
        assertThat(failedAttempt.getLastError()).isEqualTo("MailSendException");
        assertThat(failedAttempt.getNextAttemptAt()).isEqualTo(START.plusSeconds(10));

        clock.set(START.plusSeconds(10));
        jobs.sendDueReminders();
        jobs.sendDueReminders();

        assertThat(reminder(sessionId, endTime).getStatus()).isEqualTo(SessionReminderStatus.SENT);
        verify(mailSender, times(2)).send(any(SimpleMailMessage.class));
    }

    private UUID activeSession(Instant endTime) {
        return TestSessions.insertSession(jdbc, alice.id(), vehicleId, GREEN, "ACTIVE", START, endTime);
    }

    private void enqueue(UUID sessionId) {
        transactions.executeWithoutResult(status -> outbox.enqueue(sessions.findById(sessionId).orElseThrow(),
                clock.instant()));
    }

    private SessionReminder reminder(UUID sessionId, Instant endTime) {
        return reminders.findBySessionIdAndEndTimeSnapshot(sessionId, endTime).orElseThrow();
    }

    private String vehiclePlate() {
        return jdbc.queryForObject("select license_plate from vehicles where id = ?", String.class, vehicleId);
    }
}