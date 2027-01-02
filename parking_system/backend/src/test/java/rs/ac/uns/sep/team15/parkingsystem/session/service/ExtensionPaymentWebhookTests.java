package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.parkingsystem.notification.repository.SessionReminderRepository;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspClient;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspTransactionStatus;
import rs.ac.uns.sep.team15.parkingsystem.payment.controller.WebhookController;
import rs.ac.uns.sep.team15.parkingsystem.payment.dto.PspRefundAcknowledgement;
import rs.ac.uns.sep.team15.parkingsystem.payment.dto.PspStatusResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingSessionRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingRefundRequestRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingRefundRequest;
import rs.ac.uns.sep.team15.parkingsystem.session.model.RefundRequestStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.service.RefundJob;
import rs.ac.uns.sep.team15.parkingsystem.session.service.RefundOutboxService;
import rs.ac.uns.sep.team15.parkingsystem.support.MutableClock;
import rs.ac.uns.sep.team15.parkingsystem.support.TestClockConfig;
import rs.ac.uns.sep.team15.parkingsystem.support.TestSessions;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers.TestUser;
import rs.ac.uns.sep.team15.parkingsystem.support.TestVehicles;
import rs.ac.uns.sep.team15.parkingsystem.support.TestWebhooks;
import rs.ac.uns.sep.team15.parkingsystem.support.TestWebhooks.Event;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.VehicleRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
@TestPropertySource(properties = "parking.refund.poll-interval-ms=3600000")
@ExtendWith(OutputCaptureExtension.class)
class ExtensionPaymentWebhookTests {

    @TestConfiguration(proxyBeanMethods = false)
    static class RetryTemplateConfig {

        @Bean
        @Primary
        RetryableTransactionTemplate retryableTransactionTemplate(PlatformTransactionManager transactionManager) {
            return new RetryableTransactionTemplate(transactionManager);
        }
    }

    static class RetryableTransactionTemplate extends TransactionTemplate {

        private final AtomicBoolean failAfterCallback = new AtomicBoolean();

        RetryableTransactionTemplate(PlatformTransactionManager transactionManager) {
            super(transactionManager);
        }

        void failNextAfterCallback() {
            failAfterCallback.set(true);
        }

        @Override
        public <T> T execute(TransactionCallback<T> action) {
            if (!failAfterCallback.compareAndSet(true, false)) {
                return super.execute(action);
            }
            return super.execute(status -> {
                T result = action.doInTransaction(status);
                throw new ObjectOptimisticLockingFailureException(ParkingSessionRepository.class, "test-conflict");
            });
        }
    }

    private static final Instant START = Instant.parse("2027-01-18T15:40:00Z");
    private static final Instant END = Instant.parse("2027-01-18T16:40:00Z");
    private static final Instant PAID_AT = END.minusSeconds(1);
    private static final Instant RECEIVED_AT = END.plusSeconds(5);
    private static final UUID GREEN = UUID.fromString("a0000000-0000-4000-8000-000000000003");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private SessionJobService jobs;

    @Autowired
    private UserRepository users;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private ParkingSessionRepository sessions;

    @Autowired
    private SessionReminderRepository reminders;

    @Autowired
    private ParkingRefundRequestRepository refundRequests;

    @Autowired
    private RefundOutboxService refundOutbox;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private RetryableTransactionTemplate transactionTemplate;

    @Autowired
    private PaymentReconciliationService reconciliation;

    @MockitoBean
    private PspClient pspClient;


    private TestUser alice;
    private UUID sessionId;
    private UUID merchantOrderId;

    @BeforeEach
    void setUp() {
        TestSessions.deleteAll(jdbc);
        clock.set(START);
        alice = TestUsers.create(users);
        UUID vehicleId = TestVehicles.create(vehicles, alice.id());
        sessionId = TestSessions.insertSession(jdbc, alice.id(), vehicleId, GREEN, "ACTIVE", START, END);
        merchantOrderId = TestSessions.insertOrder(jdbc, sessionId, alice.id(), "EXTENSION", "70.00", 60, START);
        jdbc.update("update parking_orders set status = 'PENDING_PAYMENT', psp_transaction_id = ?"
                        + " where merchant_order_id = ?",
                "psp-" + merchantOrderId, merchantOrderId);
        when(pspClient.requestRefund(any())).thenAnswer(invocation ->
                new PspRefundAcknowledgement(invocation.getArgument(0).toString(), "PENDING"));
    }

    @AfterEach
    void tearDown() {
        TestSessions.deleteAll(jdbc);
    }

    @Test
    void paymentBeforeEndCanReopenExpiredSessionWhenWebhookArrivesLate() throws Exception {
        clock.set(RECEIVED_AT);
        assertThat(jobs.expireEndedSessions()).isOne();

        Event payment = TestWebhooks.event(merchantOrderId, "SUCCESS", "70.00", PAID_AT.toString());
        assertThat(send(payment)).isEqualTo(200);

        assertThat(sessions.findById(sessionId).orElseThrow().getStatus().name()).isEqualTo("ACTIVE");
        assertThat(sessions.findById(sessionId).orElseThrow().getEndTime()).isEqualTo(END.plusSeconds(3600));
        assertThat(reminders.findBySessionIdAndEndTimeSnapshot(sessionId, END.plusSeconds(3600))).isPresent();
        assertThat(value("select status from parking_orders where merchant_order_id = ?", merchantOrderId))
                .isEqualTo("PAID");
        assertThat(jdbc.queryForList("select old_status || '>' || new_status from status_history"
                + " where entity_type = 'SESSION' and entity_id = ? order by changed_at", String.class, sessionId))
                .containsExactly("ACTIVE>EXPIRED", "EXPIRED>ACTIVE");
    }

    @Test
    void statusQueryAppliesExtensionBeforeLateWebhookWithoutExtendingTwice() throws Exception {
        clock.set(RECEIVED_AT);
        assertThat(jobs.expireEndedSessions()).isOne();
        when(pspClient.status(merchantOrderId)).thenReturn(Optional.of(new PspStatusResponse(
                merchantOrderId.toString(), "psp-" + merchantOrderId, PspTransactionStatus.SUCCESS,
                new BigDecimal("70.00"), "RSD", PAID_AT)));

        reconciliation.reconcile();
        assertThat(sessions.findById(sessionId).orElseThrow().getEndTime()).isEqualTo(END.plusSeconds(3600));

        assertThat(send(TestWebhooks.event(merchantOrderId, "SUCCESS", "70.00", PAID_AT.toString())))
                .isEqualTo(200);
        assertThat(sessions.findById(sessionId).orElseThrow().getEndTime()).isEqualTo(END.plusSeconds(3600));
        assertThat(value("select status from parking_orders where merchant_order_id = ?", merchantOrderId))
                .isEqualTo("PAID");
        assertThat(refundRequestCount()).isEqualTo("0");
    }

    @ParameterizedTest(name = "Payment confirmed {0} seconds after session end requires a refund")
    @ValueSource(longs = {0, 1})
    void paymentAtOrAfterEndRequiresRefundAndKeepsExpiredSession(long secondsAfterEnd) throws Exception {
        clock.set(RECEIVED_AT);
        assertThat(jobs.expireEndedSessions()).isOne();

        Event payment = TestWebhooks.event(merchantOrderId, "SUCCESS", "70.00",
                END.plusSeconds(secondsAfterEnd).toString());
        assertThat(send(payment)).isEqualTo(200);

        assertThat(sessions.findById(sessionId).orElseThrow().getStatus().name()).isEqualTo("EXPIRED");
        assertThat(sessions.findById(sessionId).orElseThrow().getEndTime()).isEqualTo(END);
        assertThat(value("select status from parking_orders where merchant_order_id = ?", merchantOrderId))
                .isEqualTo("REFUND_PENDING");
        assertThat(refundRequestCount()).isEqualTo("1");
        assertThat(jdbc.queryForList("select old_status || '>' || new_status from status_history"
                + " where entity_type = 'SESSION' and entity_id = ? order by changed_at", String.class, sessionId))
                .containsExactly("ACTIVE>EXPIRED");
        assertThat(send(payment)).isEqualTo(200);
        assertThat(refundRequestCount()).isEqualTo("1");
    }

    @Test
    void overlappingSessionInTheGapRequiresRefundWithoutCancellingParking() throws Exception {
        UUID vehicleId = jdbc.queryForObject("select vehicle_id from parking_sessions where id = ?", UUID.class,
                sessionId);
        TestSessions.insertSession(jdbc, alice.id(), vehicleId, GREEN, "ACTIVE",
                END.plusSeconds(1800), END.plusSeconds(5400));
        clock.set(RECEIVED_AT);
        assertThat(jobs.expireEndedSessions()).isOne();

        Event payment = TestWebhooks.event(merchantOrderId, "SUCCESS", "70.00", PAID_AT.toString());
        assertThat(send(payment)).isEqualTo(200);

        assertThat(sessions.findById(sessionId).orElseThrow().getStatus().name()).isEqualTo("EXPIRED");
        assertThat(sessions.findById(sessionId).orElseThrow().getEndTime()).isEqualTo(END);
        assertThat(value("select status from parking_orders where merchant_order_id = ?", merchantOrderId))
                .isEqualTo("REFUND_PENDING");
        assertThat(refundRequestCount()).isEqualTo("1");
        assertThat(jdbc.queryForList("select old_status || '>' || new_status from status_history"
                + " where entity_type = 'SESSION' and entity_id = ? order by changed_at", String.class, sessionId))
                .containsExactly("ACTIVE>EXPIRED");
    }

    @Test
    void extensionWhoseNewEndHasPassedIsReopenedThenExpiredInOneWebhook() throws Exception {
        clock.set(END.plusSeconds(7200));
        assertThat(jobs.expireEndedSessions()).isOne();

        Event payment = TestWebhooks.event(merchantOrderId, "SUCCESS", "70.00", PAID_AT.toString());
        assertThat(send(payment)).isEqualTo(200);

        assertThat(sessions.findById(sessionId).orElseThrow().getStatus().name()).isEqualTo("EXPIRED");
        assertThat(sessions.findById(sessionId).orElseThrow().getEndTime()).isEqualTo(END.plusSeconds(3600));
        assertThat(jdbc.queryForList("select old_status || '>' || new_status from status_history"
                + " where entity_type = 'SESSION' and entity_id = ? order by changed_at", String.class, sessionId))
                .containsExactly("ACTIVE>EXPIRED", "EXPIRED>ACTIVE", "ACTIVE>EXPIRED");
    }

    @Test
    void retriesWebhookWhenExpiryWinsAfterSessionWasRead(CapturedOutput output) throws Exception {
        clock.set(RECEIVED_AT);
        transactionTemplate.failNextAfterCallback();

        Event payment = TestWebhooks.event(merchantOrderId, "SUCCESS", "70.00", PAID_AT.toString());
        assertThat(send(payment)).isEqualTo(200);

        assertThat(output).contains("retrying after optimistic lock conflict");
        assertThat(sessions.findById(sessionId).orElseThrow().getStatus().name()).isEqualTo("ACTIVE");
        assertThat(sessions.findById(sessionId).orElseThrow().getEndTime()).isEqualTo(END.plusSeconds(3600));
        assertThat(value("select count(*) from webhook_events where order_id ="
                + " (select id from parking_orders where merchant_order_id = ?)", merchantOrderId)).isEqualTo("1");
    }

    @Test
    void refundIntentRetriesSubmissionAndRemainsSinglePerOrder() throws Exception {
        clock.set(RECEIVED_AT);
        assertThat(jobs.expireEndedSessions()).isOne();
        Event payment = TestWebhooks.event(merchantOrderId, "SUCCESS", "70.00", END.plusSeconds(1).toString());
        assertThat(send(payment)).isEqualTo(200);

        UUID orderId = jdbc.queryForObject("select id from parking_orders where merchant_order_id = ?", UUID.class,
                merchantOrderId);
        ParkingRefundRequest request = refundRequests.findByOrderId(orderId).orElseThrow();
        assertThat(request.getStatus()).isEqualTo(RefundRequestStatus.PENDING);
        RefundJob firstAttempt = refundOutbox.claimBatch().getFirst();
        assertThat(firstAttempt.merchantOrderId()).isEqualTo(merchantOrderId);
        refundOutbox.retry(firstAttempt.requestId(), null, "timeout");
        assertThat(refundRequests.findById(firstAttempt.requestId()).orElseThrow().getNextAttemptAt())
                .isEqualTo(RECEIVED_AT.plusSeconds(10));

        clock.set(RECEIVED_AT.plusSeconds(10));
        RefundJob retry = refundOutbox.claimBatch().getFirst();
        assertThat(retry.requestId()).isEqualTo(firstAttempt.requestId());
        refundOutbox.markSubmitted(retry.requestId(), 202);
        refundOutbox.markSubmitted(retry.requestId(), 202);

        assertThat(refundRequests.findById(retry.requestId()).orElseThrow().getStatus())
                .isEqualTo(RefundRequestStatus.SUBMITTED);
        assertThat(refundRequests.count()).isEqualTo(1);
    }

    private int send(Event event) throws Exception {
        byte[] body = event.json().getBytes(StandardCharsets.UTF_8);
        String timestamp = String.valueOf(clock.instant().getEpochSecond());
        return mvc.perform(post(WebhookController.PATH).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("X-Event-Id", event.eventId())
                        .header("X-Timestamp", timestamp)
                        .header("X-Signature", TestWebhooks.sign(TestWebhooks.SECRET, timestamp,
                                WebhookController.PATH, body)))
                .andReturn().getResponse().getStatus();
    }

    private String value(String sql, UUID id) {
        return jdbc.queryForObject(sql, String.class, id);
    }

    private String refundRequestCount() {
        return jdbc.queryForObject("select count(*) from parking_refund_requests where parking_order_id ="
                + " (select id from parking_orders where merchant_order_id = ?)", String.class, merchantOrderId);
    }
}