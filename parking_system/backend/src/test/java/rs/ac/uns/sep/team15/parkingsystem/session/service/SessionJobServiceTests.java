package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import rs.ac.uns.sep.team15.parkingsystem.common.exception.ServiceUnavailableException;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspClient;
import rs.ac.uns.sep.team15.parkingsystem.support.MutableClock;
import rs.ac.uns.sep.team15.parkingsystem.support.TestClockConfig;
import rs.ac.uns.sep.team15.parkingsystem.support.TestPsp;
import rs.ac.uns.sep.team15.parkingsystem.support.TestSessions;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers.TestUser;
import rs.ac.uns.sep.team15.parkingsystem.support.TestVehicles;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.VehicleRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real transactions, so not {@code @Transactional}. The jobs' methods are called directly, with a mutable clock. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class SessionJobServiceTests {

    private static final UUID GREEN = UUID.fromString("a0000000-0000-4000-8000-000000000003");
    private static final Instant MON_17_30 = Instant.parse("2027-01-18T16:30:00Z");
    private static final Instant T10 = Instant.parse("2027-01-18T10:00:00Z");

    @Autowired
    private SessionJobService jobs;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private UserRepository users;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private PspClient pspClient;

    private TestUser alice;
    private UUID car;

    @BeforeEach
    void setUp() {
        TestSessions.deleteAll(jdbc);
        clock.set(MON_17_30);
        alice = TestUsers.create(users);
        car = TestVehicles.create(vehicles, alice.id());
        pspDown();
    }

    @AfterEach
    void tearDown() {
        TestSessions.deleteAll(jdbc);
    }

    @Test
    void ttlCancelsAtFifteenMinutes() throws Exception {
        UUID m = checkout(503);
        UUID sessionId = sessionOf(m);

        clock.set(MON_17_30.plus(Duration.ofMinutes(15)).minusSeconds(1));
        assertThat(jobs.cancelAbandonedOrders()).isZero();
        assertThat(orderStatus(m)).isEqualTo("CREATED");

        clock.set(MON_17_30.plus(Duration.ofMinutes(15)));
        assertThat(jobs.cancelAbandonedOrders()).isOne();

        assertThat(orderStatus(m)).isEqualTo("CANCELLED");
        assertThat(sessionStatus(sessionId)).isEqualTo("CANCELLED");
        assertThat(row("ORDER", orderId(m), "CANCELLED")).containsEntry("old_status", "CREATED")
                .containsEntry("new_status", "CANCELLED").containsEntry("reason", "ORDER_TTL")
                .containsEntry("actor_user_id", null);
        assertThat(row("SESSION", sessionId, "CANCELLED")).containsEntry("old_status", "PENDING_PAYMENT")
                .containsEntry("new_status", "CANCELLED").containsEntry("reason", "ORDER_CANCELLED")
                .containsEntry("actor_user_id", null);
        assertThat(changedAt("ORDER", orderId(m), "CANCELLED")).isEqualTo(clock.instant());
        assertThat(changedAt("SESSION", sessionId, "CANCELLED")).isEqualTo(clock.instant());
    }

    @Test
    void ttlKeepsYoungerOrder() throws Exception {
        clock.set(MON_17_30.minus(Duration.ofMinutes(20)));
        UUID old = checkout(503);
        clock.set(MON_17_30);
        UUID young = checkout(503);

        assertThat(jobs.cancelAbandonedOrders()).isOne();

        assertThat(orderStatus(old)).isEqualTo("CANCELLED");
        assertThat(orderStatus(young)).isEqualTo("CREATED");
    }

    @Test
    void jobsNeverTouchPendingPayment() throws Exception {
        doAnswer(invocation -> TestPsp.created(invocation.getArgument(0)))
                .when(pspClient).initTransaction(any(), any(), any());
        UUID m = checkout(200);
        clock.advance(Duration.ofHours(2));

        assertThat(jobs.cancelAbandonedOrders()).isZero();
        assertThat(jobs.expireEndedSessions()).isZero();

        assertThat(orderStatus(m)).isEqualTo("PENDING_PAYMENT");
        assertThat(sessionStatus(sessionOf(m))).isEqualTo("PENDING_PAYMENT");
    }

    @Test
    void ttlLeavesSessionOfExtensionOrder() {
        UUID sessionId = TestSessions.insertSession(jdbc, alice.id(), car, GREEN, "ACTIVE", MON_17_30,
                MON_17_30.plus(Duration.ofHours(2)));
        UUID m = TestSessions.insertOrder(jdbc, sessionId, alice.id(), "EXTENSION", "100.00", 60, MON_17_30);
        clock.advance(Duration.ofMinutes(15));

        assertThat(jobs.cancelAbandonedOrders()).isOne();

        assertThat(orderStatus(m)).isEqualTo("CANCELLED");
        assertThat(sessionStatus(sessionId)).isEqualTo("ACTIVE");
        assertThat(rows("SESSION", sessionId)).isZero();
    }

    @Test
    void expiresEndedSessionAtEndTime() {
        UUID sessionId = activeSession(T10.minusSeconds(3600), T10);
        clock.set(T10.plus(Duration.ofMinutes(7)));

        assertThat(jobs.expireEndedSessions()).isOne();

        assertThat(sessionStatus(sessionId)).isEqualTo("EXPIRED");
        assertThat(row("SESSION", sessionId, "EXPIRED")).containsEntry("old_status", "ACTIVE")
                .containsEntry("new_status", "EXPIRED").containsEntry("reason", "SESSION_ENDED")
                .containsEntry("actor_user_id", null);
        assertThat(changedAt("SESSION", sessionId, "EXPIRED")).isEqualTo(T10);
    }

    @Test
    void keepsSessionBeforeEndTime() {
        UUID sessionId = activeSession(T10, T10.plus(Duration.ofMinutes(8)));
        clock.set(T10.plus(Duration.ofMinutes(7)));

        assertThat(jobs.expireEndedSessions()).isZero();

        assertThat(sessionStatus(sessionId)).isEqualTo("ACTIVE");
    }

    @Test
    void expiresSessionEndingExactlyNow() {
        UUID sessionId = activeSession(T10.minusSeconds(3600), T10);
        clock.set(T10);

        assertThat(jobs.expireEndedSessions()).isOne();

        assertThat(sessionStatus(sessionId)).isEqualTo("EXPIRED");
    }

    @Test
    void secondRunChangesNothing() throws Exception {
        UUID sessionId = activeSession(T10.minusSeconds(3600), T10);
        UUID m = checkout(503);
        clock.advance(Duration.ofMinutes(15));
        assertThat(jobs.expireEndedSessions()).isOne();
        assertThat(jobs.cancelAbandonedOrders()).isOne();
        long historyRows = count("select count(*) from status_history");

        assertThat(jobs.expireEndedSessions()).isZero();
        assertThat(jobs.cancelAbandonedOrders()).isZero();

        assertThat(count("select count(*) from status_history")).isEqualTo(historyRows);
        assertThat(sessionStatus(sessionId)).isEqualTo("EXPIRED");
        assertThat(orderStatus(m)).isEqualTo("CANCELLED");
    }

    @Test
    void concurrentExpiryRunsExpireOnce() throws Exception {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ids.add(activeSession(T10.minusSeconds(3600), T10.plusSeconds(i)));
        }
        clock.set(T10.plus(Duration.ofMinutes(1)));

        List<Integer> changed = runConcurrently(2, () -> jobs.expireEndedSessions());

        assertThat(changed.stream().mapToInt(Integer::intValue).sum()).isEqualTo(10);
        for (UUID id : ids) {
            assertThat(sessionStatus(id)).isEqualTo("EXPIRED");
            assertThat(rows("SESSION", id)).isOne();
        }
    }

    @Test
    void concurrentTtlRunsCancelOnce() throws Exception {
        List<UUID> orders = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            orders.add(checkout(503));
        }
        clock.advance(Duration.ofMinutes(15));

        List<Integer> changed = runConcurrently(2, () -> jobs.cancelAbandonedOrders());

        assertThat(changed.stream().mapToInt(Integer::intValue).sum()).isEqualTo(10);
        for (UUID m : orders) {
            assertThat(orderStatus(m)).isEqualTo("CANCELLED");
            assertThat(count("select count(*) from status_history where entity_type = 'ORDER' and entity_id = ?"
                    + " and new_status = 'CANCELLED'", orderId(m))).isOne();
            assertThat(count("select count(*) from status_history where entity_type = 'SESSION' and entity_id = ?"
                    + " and new_status = 'CANCELLED'", sessionOf(m))).isOne();
        }
    }

    private void pspDown() {
        when(pspClient.initTransaction(any(), any(), any())).thenThrow(new ServiceUnavailableException("PSP down"));
    }

    private UUID activeSession(Instant start, Instant end) {
        return TestSessions.insertSession(jdbc, alice.id(), car, GREEN, "ACTIVE", start, end);
    }

    private static List<Integer> runConcurrently(int threads, Callable<Integer> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<Integer> values = new ArrayList<>();
            for (Future<Integer> result : results) {
                values.add(result.get(30, TimeUnit.SECONDS));
            }
            return values;
        } finally {
            pool.shutdownNow();
        }
    }

    private UUID checkout(int expectedStatus) throws Exception {
        UUID key = UUID.randomUUID();
        mvc.perform(post("/api/sessions").with(alice.login()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"zoneId\":\"%s\",\"vehicleId\":\"%s\",\"durationMin\":60,\"expectedPrice\":{\"amount\":\"100.00\",\"currency\":\"RSD\"},\"idempotencyKey\":\"%s\"}"
                                .formatted(GREEN, car, key)))
                .andExpect(status().is(expectedStatus));
        return jdbc.queryForObject("select merchant_order_id from parking_orders where idempotency_key = ?",
                UUID.class, key);
    }

    private UUID orderId(UUID merchantOrderId) {
        return jdbc.queryForObject("select id from parking_orders where merchant_order_id = ?", UUID.class,
                merchantOrderId);
    }

    private UUID sessionOf(UUID merchantOrderId) {
        return jdbc.queryForObject("select session_id from parking_orders where merchant_order_id = ?", UUID.class,
                merchantOrderId);
    }

    private String orderStatus(UUID merchantOrderId) {
        return jdbc.queryForObject("select status from parking_orders where merchant_order_id = ?", String.class,
                merchantOrderId);
    }

    private String sessionStatus(UUID sessionId) {
        return jdbc.queryForObject("select status from parking_sessions where id = ?", String.class, sessionId);
    }

    private Map<String, Object> row(String entityType, UUID entityId, String newStatus) {
        return jdbc.queryForMap("select old_status, new_status, reason, actor_user_id from status_history"
                + " where entity_type = ? and entity_id = ? and new_status = ?", entityType, entityId, newStatus);
    }

    private Instant changedAt(String entityType, UUID entityId, String newStatus) {
        return jdbc.queryForObject("select changed_at from status_history where entity_type = ? and entity_id = ?"
                + " and new_status = ?", OffsetDateTime.class, entityType, entityId, newStatus).toInstant();
    }

    private long rows(String entityType, UUID entityId) {
        return count("select count(*) from status_history where entity_type = ? and entity_id = ?", entityType,
                entityId);
    }

    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }
}
