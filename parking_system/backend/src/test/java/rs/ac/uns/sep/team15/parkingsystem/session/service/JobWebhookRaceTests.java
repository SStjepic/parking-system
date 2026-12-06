package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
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
import rs.ac.uns.sep.team15.parkingsystem.payment.controller.WebhookController;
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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** AC6.6: the TTL job and a SUCCESS webhook on one CREATED order. Both lock the order, so one applies first. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class JobWebhookRaceTests {

    private static final Instant MON_17_30 = Instant.parse("2027-01-18T16:30:00Z");
    private static final String OCCURRED = MON_17_30.plusSeconds(60).toString();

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

    @BeforeEach
    void setUp() {
        TestSessions.deleteAll(jdbc);
        alice = TestUsers.create(users);
        when(pspClient.initTransaction(any(), any(), any())).thenThrow(new ServiceUnavailableException("PSP down"));
    }

    @AfterEach
    void tearDown() {
        TestSessions.deleteAll(jdbc);
    }

    @Test
    void webhookThenJob() throws Exception {
        UUID m = abandonedOrder();

        assertThat(sendSuccess(m)).isEqualTo(200);
        assertThat(jobs.cancelAbandonedOrders()).isZero();

        assertThat(orderStatus(m)).isEqualTo("PAID");
        assertThat(sessionStatus(m)).isEqualTo("ACTIVE");
    }

    @Test
    void jobThenWebhook() throws Exception {
        UUID m = abandonedOrder();

        assertThat(jobs.cancelAbandonedOrders()).isOne();
        assertThat(sendSuccess(m)).isEqualTo(200);

        assertThat(orderStatus(m)).isEqualTo("REFUND_PENDING");
        assertThat(sessionStatus(m)).isEqualTo("CANCELLED");
    }

    @Test
    void concurrentJobAndWebhook() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < 20; i++) {
                UUID m = abandonedOrder();
                CountDownLatch start = new CountDownLatch(1);
                Future<Integer> webhook = pool.submit(() -> {
                    start.await();
                    return sendSuccess(m);
                });
                Future<Integer> job = pool.submit(() -> {
                    start.await();
                    return jobs.cancelAbandonedOrders();
                });
                start.countDown();

                assertThat(webhook.get(30, TimeUnit.SECONDS)).isEqualTo(200);
                job.get(30, TimeUnit.SECONDS);
                String state = orderStatus(m) + "/" + sessionStatus(m);
                assertThat(state).isIn("PAID/ACTIVE", "REFUND_PENDING/CANCELLED");
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /** A CREATED order (the PSP was down at checkout), exactly at the TTL. A new vehicle each time, so none is busy. */
    private UUID abandonedOrder() throws Exception {
        clock.set(MON_17_30);
        UUID car = TestVehicles.create(vehicles, alice.id());
        UUID key = UUID.randomUUID();
        mvc.perform(post("/api/sessions").with(alice.login()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"zoneId\":\"a0000000-0000-4000-8000-000000000003\",\"vehicleId\":\"%s\",\"durationMin\":60,\"expectedPrice\":{\"amount\":\"100.00\",\"currency\":\"RSD\"},\"idempotencyKey\":\"%s\"}"
                                .formatted(car, key)))
                .andExpect(status().isServiceUnavailable());
        clock.advance(Duration.ofMinutes(15));
        return jdbc.queryForObject("select merchant_order_id from parking_orders where idempotency_key = ?",
                UUID.class, key);
    }

    private int sendSuccess(UUID merchantOrderId) throws Exception {
        Event event = TestWebhooks.event(merchantOrderId, "SUCCESS", "100.00", OCCURRED);
        byte[] body = event.json().getBytes(StandardCharsets.UTF_8);
        String ts = String.valueOf(clock.instant().getEpochSecond());
        return mvc.perform(post(WebhookController.PATH).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("X-Event-Id", event.eventId())
                        .header("X-Timestamp", ts)
                        .header("X-Signature", TestWebhooks.sign(TestWebhooks.SECRET, ts, WebhookController.PATH, body)))
                .andReturn().getResponse().getStatus();
    }

    private String orderStatus(UUID merchantOrderId) {
        return jdbc.queryForObject("select status from parking_orders where merchant_order_id = ?", String.class,
                merchantOrderId);
    }

    private String sessionStatus(UUID merchantOrderId) {
        return jdbc.queryForObject("select s.status from parking_sessions s join parking_orders o on o.session_id = s.id"
                + " where o.merchant_order_id = ?", String.class, merchantOrderId);
    }
}
