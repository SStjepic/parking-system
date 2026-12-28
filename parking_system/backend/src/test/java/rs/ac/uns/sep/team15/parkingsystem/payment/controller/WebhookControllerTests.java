package rs.ac.uns.sep.team15.parkingsystem.payment.controller;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import rs.ac.uns.sep.team15.parkingsystem.common.exception.ServiceUnavailableException;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspClient;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspTransactionStatus;
import rs.ac.uns.sep.team15.parkingsystem.payment.dto.PspStatusResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.service.PaymentReconciliationService;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingOrder;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;
import rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.StatusHistory;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingOrderRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingSessionRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.StatusHistoryRepository;
import rs.ac.uns.sep.team15.parkingsystem.support.MutableClock;
import rs.ac.uns.sep.team15.parkingsystem.support.TestClockConfig;
import rs.ac.uns.sep.team15.parkingsystem.support.TestPsp;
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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class WebhookControllerTests {

    private static final String PATH = "/api/payments/webhook";
    // Monday 17:30 in Belgrade: Green charges 100 RSD for the first hour.
    private static final Instant MON_17_30 = Instant.parse("2027-01-18T16:30:00Z");
    private static final Instant MON_17_31 = MON_17_30.plusSeconds(60);
    private static final String GREEN = "a0000000-0000-4000-8000-000000000003";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private UserRepository users;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private ParkingOrderRepository orders;

    @Autowired
    private ParkingSessionRepository sessions;

    @Autowired
    private StatusHistoryRepository history;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PaymentReconciliationService reconciliation;

    @MockitoBean
    private PspClient pspClient;

    private TestUser alice;
    private UUID car;

    @BeforeEach
    void setUp() {
        clock.set(MON_17_30);
        alice = TestUsers.create(users);
        car = TestVehicles.create(vehicles, alice.id());
        when(pspClient.initTransaction(any(), any(), any()))
                .thenAnswer(invocation -> TestPsp.created(invocation.getArgument(0)));
    }

    @AfterEach
    void tearDown() {
        TestSessions.deleteAll(jdbc);
    }

    @Test
    void successActivatesSession() throws Exception {
        UUID m = pendingOrder();
        clock.set(MON_17_31.plusSeconds(5));
        Event event = TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString());

        send(event).andExpect(status().isOk()).andExpect(content().string(""));

        ParkingOrder order = order(m);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(order.getPaidAt()).isEqualTo(MON_17_31);
        assertThat(order.getPspTransactionId()).isEqualTo("psp-" + m);
        ParkingSession session = session(m);
        assertThat(session.getStatus()).isEqualTo(SessionStatus.ACTIVE);
        assertThat(session.getStartTime()).isEqualTo(MON_17_31);
        assertThat(session.getEndTime()).isEqualTo(MON_17_31.plus(Duration.ofHours(1)));
        assertThat(jdbc.queryForObject("select count(*) from session_reminders where session_id = ?", Integer.class,
                session.getId())).isEqualTo(1);
        assertThat(orderHistory(m)).containsExactly("PENDING_PAYMENT>PAID");
        assertThat(sessionHistory(m)).containsExactly("PENDING_PAYMENT>ACTIVE");
        StatusHistory row = row(StatusHistory.ORDER, order.getId(), "PAID");
        assertThat(row.getReason()).isEqualTo("PSP_SUCCESS (webhook event " + event.eventId() + ")");
        assertThat(row.getActor()).isNull();
        assertThat(row.getChangedAt()).isEqualTo(MON_17_31.plusSeconds(5));
        assertThat(eventCount()).isOne();
    }

    @Test
    void recoversWithoutBrowserOrWebhookAndDeduplicatesLateWebhook() throws Exception {
        UUID id = pendingOrder();
        clock.set(MON_17_31.plusSeconds(5));
        var success = new PspStatusResponse(id.toString(), "psp-" + id, PspTransactionStatus.SUCCESS,
                new BigDecimal("100.00"), "RSD", MON_17_31);
        when(pspClient.status(id))
                .thenThrow(new ServiceUnavailableException("Temporary outage"))
                .thenReturn(Optional.of(success));

        reconciliation.reconcile();
        assertThat(order(id).getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);

        reconciliation.reconcile();
        assertThat(order(id).getPaidAt()).isEqualTo(MON_17_31);
        assertThat(session(id).getStatus()).isEqualTo(SessionStatus.ACTIVE);

        send(TestWebhooks.event(id, "SUCCESS", "100.00", MON_17_31.toString())).andExpect(status().isOk());
        assertThat(orderHistory(id)).containsExactly("PENDING_PAYMENT>PAID");
        assertThat(sessionHistory(id)).containsExactly("PENDING_PAYMENT>ACTIVE");
    }

    @Test
    void verifiedExpiryClosesAnAbandonedPendingPurchase() throws Exception {
        UUID id = pendingOrder();
        clock.set(MON_17_31);
        when(pspClient.status(id)).thenReturn(Optional.of(new PspStatusResponse(id.toString(), "psp-" + id,
                PspTransactionStatus.EXPIRED, new BigDecimal("100.00"), "RSD", MON_17_31)));

        reconciliation.reconcile();

        assertThat(order(id).getStatus()).isEqualTo(OrderStatus.FAILED);
        assertThat(session(id).getStatus()).isEqualTo(SessionStatus.CANCELLED);
    }

    @Test
    void successForCreatedOrderStoresPspTransactionId() throws Exception {
        UUID m = createdOrder();

        send(TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_30.toString()).withPspTransactionId("psp-late"))
                .andExpect(status().isOk());

        assertThat(order(m).getPspTransactionId()).isEqualTo("psp-late");
        assertThat(orderHistory(m)).containsExactly("CREATED>PAID");
        assertThat(session(m).getStatus()).isEqualTo(SessionStatus.ACTIVE);
    }

    @Test
    void occurredBeforeOrderCreationStartsAtCreation() throws Exception {
        UUID m = pendingOrder();

        send(TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_30.minusSeconds(600).toString()))
                .andExpect(status().isOk());

        assertThat(session(m).getStartTime()).isEqualTo(MON_17_30);
        assertThat(order(m).getPaidAt()).isEqualTo(MON_17_30);
    }

    @Test
    void lateDeliveryKeepsOriginalStart() throws Exception {
        UUID m = pendingOrder();
        clock.set(MON_17_31.plus(Duration.ofMinutes(30)));

        send(TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString())).andExpect(status().isOk());

        ParkingSession session = session(m);
        assertThat(session.getStatus()).isEqualTo(SessionStatus.ACTIVE);
        assertThat(session.getStartTime()).isEqualTo(MON_17_31);
        assertThat(session.getEndTime()).isEqualTo(MON_17_31.plus(Duration.ofHours(1)));
    }

    @Test
    void successAfterPaidTimeEndedExpires() throws Exception {
        UUID m = pendingOrder();
        Instant received = MON_17_31.plus(Duration.ofHours(2));
        clock.set(received);

        send(TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString())).andExpect(status().isOk());

        assertThat(order(m).getStatus()).isEqualTo(OrderStatus.PAID);
        ParkingSession session = session(m);
        assertThat(session.getStatus()).isEqualTo(SessionStatus.EXPIRED);
        assertThat(session.getEndTime()).isEqualTo(MON_17_31.plus(Duration.ofHours(1)));
        // Same changed_at, so the order between the two rows comes from the chain, not the timestamp.
        assertThat(sessionHistory(m)).containsExactlyInAnyOrder("PENDING_PAYMENT>ACTIVE", "ACTIVE>EXPIRED");
        assertThat(history.findByEntityTypeAndEntityIdOrderByChangedAtAscIdAsc(StatusHistory.SESSION, session.getId()))
                .filteredOn(row -> row.getOldStatus() != null)
                .allSatisfy(row -> assertThat(row.getChangedAt()).isEqualTo(received))
                .anySatisfy(row -> assertThat(row.getReason()).isEqualTo("PAID_TIME_ENDED"));
    }

    @Test
    void retrySignedLaterIsAccepted() throws Exception {
        UUID m = pendingOrder();
        clock.set(MON_17_31.plus(Duration.ofMinutes(30)));
        Event event = TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString());

        send(event).andExpect(status().isOk());
        clock.advance(Duration.ofMinutes(10));
        send(event).andExpect(status().isOk());

        assertThat(orderHistory(m)).containsExactly("PENDING_PAYMENT>PAID");
        assertThat(eventCount()).isOne();
    }

    @Test
    void amountMismatchRefunds(CapturedOutput output) throws Exception {
        UUID m = pendingOrder();

        send(TestWebhooks.event(m, "SUCCESS", "101.00", MON_17_31.toString())).andExpect(status().isOk());

        assertRefundedWithoutSession(m, "AMOUNT_MISMATCH");
        assertThat(order(m).getPaidAt()).isEqualTo(MON_17_30);
        assertThat(output).contains("ALARM: AMOUNT_MISMATCH for order " + m);
    }

    @Test
    void currencyMismatchRefunds() throws Exception {
        UUID m = pendingOrder();

        send(TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString()).withAmount("100.00", "EUR"))
                .andExpect(status().isOk());

        assertRefundedWithoutSession(m, "AMOUNT_MISMATCH");
    }

    @Test
    void transactionMismatchRefunds(CapturedOutput output) throws Exception {
        UUID m = pendingOrder();

        send(TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString()).withPspTransactionId("psp-other"))
                .andExpect(status().isOk());

        assertRefundedWithoutSession(m, "TRANSACTION_MISMATCH");
        assertThat(order(m).getPspTransactionId()).isEqualTo("psp-" + m);
        assertThat(output).contains("ALARM: TRANSACTION_MISMATCH");
    }

    @Test
    void mismatchedFailureIsIgnored(CapturedOutput output) throws Exception {
        UUID m = pendingOrder();

        send(TestWebhooks.event(m, "FAILED", "101.00", MON_17_31.toString())).andExpect(status().isOk());

        assertThat(order(m).getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(session(m).getStatus()).isEqualTo(SessionStatus.PENDING_PAYMENT);
        assertThat(eventCount()).isOne();
        assertThat(output).contains("ALARM: AMOUNT_MISMATCH in a FAILED for order " + m);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAILED", "ERROR", "EXPIRED"})
    void failureStatusesFailOrder(String status) throws Exception {
        UUID pending = pendingOrder();
        UUID created = createdOrder();

        send(TestWebhooks.event(pending, status, "100.00", MON_17_31.toString())).andExpect(status().isOk());
        send(TestWebhooks.event(created, status, "100.00", MON_17_31.toString())).andExpect(status().isOk());

        for (UUID m : List.of(pending, created)) {
            ParkingOrder order = order(m);
            assertThat(order.getStatus()).isEqualTo(OrderStatus.FAILED);
            assertThat(order.getPaidAt()).isNull();
            assertThat(order.getPspTransactionId()).isEqualTo("psp-" + m);
            assertThat(session(m).getStatus()).isEqualTo(SessionStatus.CANCELLED);
            assertThat(sessionHistory(m)).containsExactly("PENDING_PAYMENT>CANCELLED");
        }
        assertThat(orderHistory(pending)).containsExactly("PENDING_PAYMENT>FAILED");
        assertThat(orderHistory(created)).containsExactly("CREATED>FAILED");
        assertThat(row(StatusHistory.ORDER, order(pending).getId(), "FAILED").getReason())
                .startsWith("PSP_" + status + " (");
    }

    @Test
    void duplicateEventIsNoOp() throws Exception {
        UUID m = pendingOrder();
        Event event = TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString());
        send(event).andExpect(status().isOk());
        Instant end = session(m).getEndTime();
        long rows = history.count();

        send(event).andExpect(status().isOk());

        assertThat(history.count()).isEqualTo(rows);
        assertThat(session(m).getEndTime()).isEqualTo(end);
        assertThat(eventCount()).isOne();
    }

    @Test
    void secondSuccessForPaidOrderIsNoOp() throws Exception {
        UUID m = pendingOrder();
        Event event = TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString());
        send(event).andExpect(status().isOk());
        Instant end = session(m).getEndTime();
        long rows = history.count();
        clock.advance(Duration.ofMinutes(5));

        send(event.withNewEventId()).andExpect(status().isOk());

        assertThat(history.count()).isEqualTo(rows);
        assertThat(session(m).getEndTime()).isEqualTo(end);
        assertThat(eventCount()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAILED", "CANCELLED"})
    void successAfterFailureOrCancelRefunds(String closed) throws Exception {
        UUID m = pendingOrder();
        TestSessions.setOrderStatus(jdbc, m, closed);
        TestSessions.cancelSession(jdbc, sessionId(m));

        send(TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString())).andExpect(status().isOk());

        ParkingOrder order = order(m);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUND_PENDING);
        assertThat(order.getPaidAt()).isEqualTo(MON_17_30);
        assertThat(orderHistory(m)).containsExactly(closed + ">REFUND_PENDING");
        assertThat(session(m).getStatus()).isEqualTo(SessionStatus.CANCELLED);
        assertThat(sessionHistory(m)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PAID", "FAILED", "CANCELLED", "REFUND_PENDING"})
    void failureForClosedOrderIsIgnored(String closed, CapturedOutput output) throws Exception {
        UUID m = pendingOrder();
        TestSessions.setOrderStatus(jdbc, m, closed);
        long rows = history.count();

        send(TestWebhooks.event(m, "EXPIRED", "100.00", MON_17_31.toString())).andExpect(status().isOk());

        assertThat(order(m).getStatus().name()).isEqualTo(closed);
        assertThat(history.count()).isEqualTo(rows);
        assertThat(output).contains("EXPIRED for order " + m + " ignored, already " + closed);
    }

    @Test
    void overlappingActivationRefunds() throws Exception {
        UUID first = pendingOrder();
        UUID second = pendingOrder();

        send(TestWebhooks.event(first, "SUCCESS", "100.00", MON_17_31.toString())).andExpect(status().isOk());
        send(TestWebhooks.event(second, "SUCCESS", "100.00", MON_17_31.toString())).andExpect(status().isOk());

        assertThat(session(first).getStatus()).isEqualTo(SessionStatus.ACTIVE);
        assertRefundedWithoutSession(second, "OVERLAP");
    }

    @Test
    void nonOverlappingLateActivationSucceeds() throws Exception {
        UUID late = pendingOrder();
        UUID current = pendingOrder();
        Instant currentStart = MON_17_30.plus(Duration.ofMinutes(70));
        clock.set(currentStart);
        send(TestWebhooks.event(current, "SUCCESS", "100.00", currentStart.toString())).andExpect(status().isOk());
        clock.set(currentStart.plus(Duration.ofMinutes(20)));

        // Paid 17:31-18:31, delivered at 19:00 while the other session runs 18:40-19:40.
        send(TestWebhooks.event(late, "SUCCESS", "100.00", MON_17_31.toString())).andExpect(status().isOk());

        assertThat(order(late).getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(session(late).getStatus()).isEqualTo(SessionStatus.EXPIRED);
        assertThat(session(current).getStatus()).isEqualTo(SessionStatus.ACTIVE);
    }

    @Test
    void overlapWithExpiredSessionRefunds() throws Exception {
        UUID first = pendingOrder();
        UUID second = pendingOrder();
        send(TestWebhooks.event(first, "SUCCESS", "100.00", MON_17_31.toString())).andExpect(status().isOk());
        jdbc.update("update parking_sessions set status = 'EXPIRED' where id = ?", sessionId(first));
        clock.set(MON_17_30.plus(Duration.ofHours(2)));

        send(TestWebhooks.event(second, "SUCCESS", "100.00", MON_17_30.plusSeconds(1800).toString()))
                .andExpect(status().isOk());

        assertRefundedWithoutSession(second, "OVERLAP");
    }

    @Test
    void deletedVehicleStillActivates() throws Exception {
        UUID m = pendingOrder();
        jdbc.update("update vehicles set deleted = true where id = ?", car);

        send(TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString())).andExpect(status().isOk());

        assertThat(session(m).getStatus()).isEqualTo(SessionStatus.ACTIVE);
    }

    @Test
    void extensionSuccessIsApplied() throws Exception {
        UUID initial = pendingOrder();
        UUID sessionId = sessionId(initial);
        Instant end = MON_17_30.plus(Duration.ofHours(1));
        TestSessions.activateSession(jdbc, sessionId, MON_17_30, end);
        UUID extension = TestSessions.insertOrder(jdbc, sessionId, alice.id(), "EXTENSION", "100.00", 60, MON_17_30);
        jdbc.update("update parking_orders set status = 'PENDING_PAYMENT', psp_transaction_id = ?"
                        + " where merchant_order_id = ?",
                "psp-" + extension, extension);

        send(TestWebhooks.event(extension, "SUCCESS", "100.00", MON_17_31.toString()))
                .andExpect(status().isOk());

        assertThat(order(extension).getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(session(extension).getStatus()).isEqualTo(SessionStatus.ACTIVE);
        assertThat(session(extension).getEndTime()).isEqualTo(end.plus(Duration.ofHours(1)));
        assertThat(eventCount()).isOne();
    }

    @Test
    void refundWebhookConfirmsRefundOnceWithoutChangingSession() throws Exception {
        UUID merchantOrderId = pendingOrder();
        UUID parkingSessionId = sessionId(merchantOrderId);
        TestSessions.insertSession(jdbc, alice.id(), car, UUID.fromString(GREEN), "ACTIVE", MON_17_30,
                MON_17_30.plus(Duration.ofHours(2)));
        send(TestWebhooks.event(merchantOrderId, "SUCCESS", "100.00", MON_17_31.toString()))
                .andExpect(status().isOk());
        assertThat(order(merchantOrderId).getStatus()).isEqualTo(OrderStatus.REFUND_PENDING);

        Event refund = TestWebhooks.event(merchantOrderId, "SUCCESS", "100.00", MON_17_31.toString());
        String refundBody = refund.json().replace("\"type\":\"PAYMENT\"", "\"type\":\"REFUND\"")
                .replace("\"status\":\"SUCCESS\"", "\"status\":\"REFUNDED\"");
        sendRaw(refund.eventId(), refundBody, now()).andExpect(status().isOk());
        sendRaw(refund.eventId(), refundBody, now()).andExpect(status().isOk());

        assertThat(order(merchantOrderId).getStatus()).isEqualTo(OrderStatus.REFUNDED);
        assertThat(orderHistory(merchantOrderId)).contains("REFUND_PENDING>REFUNDED");
        assertThat(session(merchantOrderId).getStatus()).isEqualTo(SessionStatus.CANCELLED);
        assertThat(sessionId(merchantOrderId)).isEqualTo(parkingSessionId);
        assertThat(eventCount()).isEqualTo(2);
    }

    @Test
    void unknownOrderIs404() throws Exception {
        send(TestWebhooks.event(UUID.randomUUID(), "SUCCESS", "100.00", MON_17_31.toString()))
                .andExpect(status().isNotFound());
        Event notUuid = TestWebhooks.event(UUID.randomUUID(), "SUCCESS", "100.00", MON_17_31.toString());
        sendRaw(notUuid.eventId(), notUuid.json().replace(notUuid.merchantOrderId(), "not-a-uuid"), now())
                .andExpect(status().isNotFound());

        assertThat(eventCount()).isZero();
    }

    @Test
    void invalidSignatureIs401() throws Exception {
        UUID m = pendingOrder();
        Event event = TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString());
        byte[] body = event.json().getBytes(StandardCharsets.UTF_8);
        String ts = String.valueOf(now());
        String sig = TestWebhooks.sign(TestWebhooks.SECRET, ts, PATH, body);
        String tampered = event.json().replace("100.00", "1.00");

        perform(body, null, ts, sig).andExpect(status().isUnauthorized());
        perform(body, event.eventId(), null, sig).andExpect(status().isUnauthorized());
        perform(body, event.eventId(), ts, null).andExpect(status().isUnauthorized());
        perform(body, event.eventId(), ts, "0".repeat(64)).andExpect(status().isUnauthorized());
        perform(tampered.getBytes(StandardCharsets.UTF_8), event.eventId(), ts, sig).andExpect(status().isUnauthorized());
        String otherPathSig = TestWebhooks.sign(TestWebhooks.SECRET, ts, "/api/other", body);
        perform(body, event.eventId(), ts, otherPathSig).andExpect(status().isUnauthorized());

        assertUnchanged(m);
    }

    @Test
    void staleOrFutureTimestampIs401() throws Exception {
        UUID m = pendingOrder();
        Event event = TestWebhooks.event(m, "FAILED", "100.00", MON_17_31.toString());

        sendRaw(event.eventId(), event.json(), now() - 301).andExpect(status().isUnauthorized());
        sendRaw(event.eventId(), event.json(), now() + 301).andExpect(status().isUnauthorized());
        assertUnchanged(m);

        sendRaw(event.eventId(), event.json(), now() - 300).andExpect(status().isOk());
        sendRaw(event.eventId(), event.json(), now() + 300).andExpect(status().isOk());
        assertThat(order(m).getStatus()).isEqualTo(OrderStatus.FAILED);
    }

    /** No login and no CSRF token. "No session" is checked on the real server: {@code AuthSessionCookieTests}. */
    @Test
    void needsNoLoginOrCsrfToken() throws Exception {
        UUID m = pendingOrder();

        send(TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString())).andExpect(status().isOk());

        assertThat(order(m).getStatus()).isEqualTo(OrderStatus.PAID);
    }

    @Test
    void malformedBodyIs400() throws Exception {
        UUID m = pendingOrder();
        Event event = TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString());
        String json = event.json();
        List<String> bodies = List.of(
                "{not json",
                "null",
                json.replace("\"type\":\"PAYMENT\",", ""),
                json.replace("\"type\":\"PAYMENT\"", "\"type\":\"REFUND\""),
                json.replace("\"status\":\"SUCCESS\"", "\"status\":\"DONE\""),
                json.replace("\"status\":\"SUCCESS\"", "\"status\":\"CREATED\""),
                json.replace("\"status\":\"SUCCESS\"", "\"status\":\"PENDING\""),
                json.replace("\"amount\":\"100.00\"", "\"amount\":\"1.234\""),
                json.replace("\"amount\":\"100.00\"", "\"amount\":\"lots\""),
                json.replace("\"currency\":\"RSD\"", "\"currency\":\"XYZ\""),
                json.replace(MON_17_31.toString(), "yesterday"),
                json.replace("\"paymentMethod\":\"CARD\"", "\"paymentMethod\":\"CASH\""),
                json.replace("\"pspTransactionId\":\"psp-" + m + "\"", "\"pspTransactionId\":\"" + "p".repeat(65) + "\""));
        for (String body : bodies) {
            sendRaw(event.eventId(), body, now()).andExpect(status().isBadRequest());
        }
        sendRaw("other-event", json, now()).andExpect(status().isBadRequest());

        assertUnchanged(m);
    }

    @Test
    void oversizedBodyIs400() throws Exception {
        UUID m = pendingOrder();
        Event event = TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString());
        String padded = event.json().replace("}", ",\"pad\":\"" + "x".repeat(WebhookController.MAX_BODY_BYTES) + "\"}");

        sendRaw(event.eventId(), padded, now()).andExpect(status().isBadRequest());

        assertUnchanged(m);
    }

    @Test
    void neverLogsBody(CapturedOutput output) throws Exception {
        UUID m = pendingOrder();
        Event event = TestWebhooks.event(m, "SUCCESS", "100.00", MON_17_31.toString());
        String marked = event.json().replace("}", ",\"note\":\"BODY-MARKER-7f3a\"}");

        sendRaw(event.eventId(), marked, now()).andExpect(status().isOk());
        sendRaw(event.eventId(), marked, now()).andExpect(status().isOk());

        assertThat(output).contains("Webhook event " + event.eventId()).doesNotContain("BODY-MARKER-7f3a", "GTX-");
    }

    private void assertRefundedWithoutSession(UUID m, String reason) {
        ParkingOrder order = order(m);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUND_PENDING);
        assertThat(order.getPaidAt()).isNotNull();
        assertThat(orderHistory(m)).containsExactlyInAnyOrder("PENDING_PAYMENT>PAID", "PAID>REFUND_PENDING");
        assertThat(history.findByEntityTypeAndEntityIdOrderByChangedAtAscIdAsc(StatusHistory.ORDER, order.getId()))
                .anySatisfy(row -> assertThat(row.getReason()).isEqualTo(reason));
        ParkingSession session = session(m);
        assertThat(session.getStatus()).isEqualTo(SessionStatus.CANCELLED);
        assertThat(session.getStartTime()).isNull();
        assertThat(sessionHistory(m)).containsExactly("PENDING_PAYMENT>CANCELLED");
    }

    private void assertUnchanged(UUID m) {
        assertThat(order(m).getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(session(m).getStatus()).isEqualTo(SessionStatus.PENDING_PAYMENT);
        assertThat(orderHistory(m)).isEmpty();
        assertThat(eventCount()).isZero();
    }

    private UUID pendingOrder() throws Exception {
        String json = checkout().andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(json, "$.merchantOrderId"));
    }

    /** The PSP was down at checkout, so the order never got a transaction ID. */
    private UUID createdOrder() throws Exception {
        doThrow(new ServiceUnavailableException("down")).when(pspClient).initTransaction(any(), any(), any());
        checkout().andExpect(status().isServiceUnavailable());
        doAnswer(invocation -> TestPsp.created(invocation.getArgument(0)))
                .when(pspClient).initTransaction(any(), any(), any());
        return orders.findAll().stream().filter(o -> o.getStatus() == OrderStatus.CREATED)
                .map(ParkingOrder::getMerchantOrderId).findFirst().orElseThrow();
    }

    private ResultActions checkout() throws Exception {
        return mvc.perform(post("/api/sessions").with(alice.login()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"zoneId\":\"%s\",\"vehicleId\":\"%s\",\"durationMin\":60,\"expectedPrice\":{\"amount\":\"100.00\",\"currency\":\"RSD\"},\"idempotencyKey\":\"%s\"}"
                        .formatted(GREEN, car, UUID.randomUUID())));
    }

    private ResultActions send(Event event) throws Exception {
        return sendRaw(event.eventId(), event.json(), now());
    }

    private ResultActions sendRaw(String eventId, String json, long timestamp) throws Exception {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        String ts = String.valueOf(timestamp);
        return perform(body, eventId, ts, TestWebhooks.sign(TestWebhooks.SECRET, ts, PATH, body));
    }

    private ResultActions perform(byte[] body, String eventId, String ts, String sig) throws Exception {
        var request = post(PATH).contentType(MediaType.APPLICATION_JSON).content(body);
        if (eventId != null) {
            request.header("X-Event-Id", eventId);
        }
        if (ts != null) {
            request.header("X-Timestamp", ts);
        }
        if (sig != null) {
            request.header("X-Signature", sig);
        }
        return mvc.perform(request);
    }

    private long now() {
        return clock.instant().getEpochSecond();
    }

    private ParkingOrder order(UUID merchantOrderId) {
        return orders.findAll().stream().filter(o -> o.getMerchantOrderId().equals(merchantOrderId))
                .findFirst().orElseThrow();
    }

    private UUID sessionId(UUID merchantOrderId) {
        return jdbc.queryForObject("select session_id from parking_orders where merchant_order_id = ?", UUID.class,
                merchantOrderId);
    }

    private ParkingSession session(UUID merchantOrderId) {
        return sessions.findById(sessionId(merchantOrderId)).orElseThrow();
    }

    /** Status changes after creation, as {@code OLD>NEW}. */
    private List<String> orderHistory(UUID merchantOrderId) {
        return changes(StatusHistory.ORDER, order(merchantOrderId).getId());
    }

    private List<String> sessionHistory(UUID merchantOrderId) {
        return changes(StatusHistory.SESSION, sessionId(merchantOrderId));
    }

    private List<String> changes(String type, UUID id) {
        return history.findByEntityTypeAndEntityIdOrderByChangedAtAscIdAsc(type, id).stream()
                .filter(row -> row.getOldStatus() != null && !row.getNewStatus().equals("PENDING_PAYMENT"))
                .map(row -> row.getOldStatus() + ">" + row.getNewStatus())
                .toList();
    }

    private StatusHistory row(String type, UUID id, String newStatus) {
        return history.findByEntityTypeAndEntityIdOrderByChangedAtAscIdAsc(type, id).stream()
                .filter(row -> row.getNewStatus().equals(newStatus)).findFirst().orElseThrow();
    }

    private long eventCount() {
        return jdbc.queryForObject("select count(*) from webhook_events", Long.class);
    }
}
