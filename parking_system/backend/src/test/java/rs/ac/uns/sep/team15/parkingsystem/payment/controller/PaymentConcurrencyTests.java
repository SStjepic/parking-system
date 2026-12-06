package rs.ac.uns.sep.team15.parkingsystem.payment.controller;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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

import com.jayway.jsonpath.JsonPath;

import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspClient;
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
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Real transactions and row locks, so not {@code @Transactional}. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class PaymentConcurrencyTests {

    private static final int THREADS = 8;
    private static final Instant MON_17_30 = Instant.parse("2027-01-18T16:30:00Z");
    private static final String OCCURRED = MON_17_30.plusSeconds(60).toString();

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
    void concurrentDuplicateWebhooksApplyOnce() throws Exception {
        UUID m = pendingOrder();
        Event event = TestWebhooks.event(m, "SUCCESS", "100.00", OCCURRED);

        assertThat(runConcurrently(i -> send(event))).containsOnly(200);

        assertThat(count("select count(*) from webhook_events")).isOne();
        assertThat(paidRows()).isOne();
        assertThat(status(m)).isEqualTo("PAID");
    }

    @Test
    void concurrentDifferentEventsSameOrderApplyOnce() throws Exception {
        UUID m = pendingOrder();

        assertThat(runConcurrently(i -> send(TestWebhooks.event(m, "SUCCESS", "100.00", OCCURRED)))).containsOnly(200);

        assertThat(count("select count(*) from webhook_events")).isEqualTo(THREADS);
        assertThat(paidRows()).isOne();
        assertThat(count("select count(*) from parking_sessions where status = 'ACTIVE'")).isOne();
    }

    @Test
    void concurrentActivationsOfOneVehicleActivateOne() throws Exception {
        List<UUID> orders = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            orders.add(pendingOrder());
        }

        assertThat(runConcurrently(i -> send(TestWebhooks.event(orders.get(i), "SUCCESS", "100.00", OCCURRED))))
                .containsOnly(200);

        assertThat(count("select count(*) from parking_sessions where status = 'ACTIVE'")).isOne();
        assertThat(count("select count(*) from parking_orders where status = 'PAID'")).isOne();
        assertThat(count("select count(*) from parking_orders where status = 'REFUND_PENDING'")).isEqualTo(THREADS - 1);
    }

    private List<Integer> runConcurrently(Task task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                int index = i;
                Callable<Integer> call = () -> {
                    start.await();
                    return task.run(index);
                };
                results.add(pool.submit(call));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get(30, TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    private int send(Event event) throws Exception {
        byte[] body = event.json().getBytes(StandardCharsets.UTF_8);
        String ts = String.valueOf(clock.instant().getEpochSecond());
        return mvc.perform(post(WebhookController.PATH).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("X-Event-Id", event.eventId())
                        .header("X-Timestamp", ts)
                        .header("X-Signature", TestWebhooks.sign(TestWebhooks.SECRET, ts, WebhookController.PATH, body)))
                .andReturn().getResponse().getStatus();
    }

    private UUID pendingOrder() throws Exception {
        String json = mvc.perform(post("/api/sessions").with(alice.login()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"zoneId\":\"a0000000-0000-4000-8000-000000000003\",\"vehicleId\":\"%s\",\"durationMin\":60,\"expectedPrice\":{\"amount\":\"100.00\",\"currency\":\"RSD\"},\"idempotencyKey\":\"%s\"}"
                                .formatted(car, UUID.randomUUID())))
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(json, "$.merchantOrderId"));
    }

    private long paidRows() {
        return count("select count(*) from status_history where entity_type = 'ORDER' and new_status = 'PAID'");
    }

    private String status(UUID merchantOrderId) {
        return jdbc.queryForObject("select status from parking_orders where merchant_order_id = ?", String.class,
                merchantOrderId);
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    @FunctionalInterface
    private interface Task {
        int run(int index) throws Exception;
    }
}
