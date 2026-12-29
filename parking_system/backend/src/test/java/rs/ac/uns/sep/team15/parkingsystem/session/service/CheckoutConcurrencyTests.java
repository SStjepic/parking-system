package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.support.MutableClock;
import rs.ac.uns.sep.team15.parkingsystem.support.TestClockConfig;
import rs.ac.uns.sep.team15.parkingsystem.support.TestPsp;
import rs.ac.uns.sep.team15.parkingsystem.support.TestSessions;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers.TestUser;
import rs.ac.uns.sep.team15.parkingsystem.support.TestVehicles;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.ConflictException;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.VehicleRepository;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspClient;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.CheckoutRequest;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.CheckoutResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.ExtensionRequest;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** Real transactions and row locks, so not {@code @Transactional}. */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class CheckoutConcurrencyTests {

    private static final int THREADS = 8;
    private static final UUID GREEN = UUID.fromString("a0000000-0000-4000-8000-000000000003");

    @Autowired
    private CheckoutService checkout;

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
        clock.set(Instant.parse("2027-01-18T16:30:00Z")); // Monday 17:30 in Belgrade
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
    void concurrentSameKeyCreatesOneOrder() throws Exception {
        CheckoutRequest request = new CheckoutRequest(GREEN, car, 60, new Money(new BigDecimal("100.00"), "RSD"),
                UUID.randomUUID());

        List<CheckoutResponse> responses = runConcurrently(() -> checkout.checkout(alice.id(), request));

        assertThat(responses).hasSize(THREADS);
        assertThat(responses.stream().map(CheckoutResponse::merchantOrderId).distinct()).hasSize(1);
        assertThat(responses).allSatisfy(response -> {
            assertThat(response.orderStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
            assertThat(response.paymentUrl()).isNotNull();
        });
        assertThat(count("select count(*) from parking_sessions")).isEqualTo(1);
        assertThat(count("select count(*) from parking_orders")).isEqualTo(1);
        // One creation row each, and one acknowledgement however many threads got the PSP's answer.
        assertThat(count("select count(*) from status_history where entity_type = 'SESSION'")).isEqualTo(1);
        assertThat(count("select count(*) from status_history where entity_type = 'ORDER'")).isEqualTo(2);
    }

    @Test
    void concurrentDifferentKeysForOneVehicleEachCreateAnOrder() throws Exception {
        List<CheckoutResponse> responses = runConcurrently(() -> checkout.checkout(alice.id(), new CheckoutRequest(
                GREEN, car, 60, new Money(new BigDecimal("100.00"), "RSD"), UUID.randomUUID())));

        assertThat(responses.stream().map(CheckoutResponse::merchantOrderId).distinct()).hasSize(THREADS);
        assertThat(count("select count(*) from parking_orders where status = 'PENDING_PAYMENT'")).isEqualTo(THREADS);
    }

    @Test
    void concurrentExtensionRequestsWithSameKeyCreateOneOrder() throws Exception {
        UUID sessionId = TestSessions.insertSession(jdbc, alice.id(), car, GREEN, "ACTIVE",
                clock.instant().minusSeconds(1800), clock.instant().plusSeconds(1800));
        ExtensionRequest request = new ExtensionRequest(60, new Money(new BigDecimal("70.00"), "RSD"),
                UUID.randomUUID());

        List<CheckoutResponse> responses = runConcurrently(() -> checkout.extend(alice.id(), sessionId, request));

        assertThat(responses.stream().map(CheckoutResponse::merchantOrderId).distinct()).hasSize(1);
        assertThat(count("select count(*) from parking_orders where type = 'EXTENSION'")).isEqualTo(1);
    }

    @Test
    void concurrentDifferentExtensionKeysCreateAtMostOneOpenOrder() throws Exception {
        UUID sessionId = TestSessions.insertSession(jdbc, alice.id(), car, GREEN, "ACTIVE",
                clock.instant().minusSeconds(1800), clock.instant().plusSeconds(1800));

        List<CheckoutResponse> responses = runConcurrently(() -> {
            try {
                return checkout.extend(alice.id(), sessionId, new ExtensionRequest(60,
                        new Money(new BigDecimal("70.00"), "RSD"), UUID.randomUUID()));
            } catch (ConflictException e) {
                return null;
            }
        });

        assertThat(responses).filteredOn(java.util.Objects::nonNull).hasSize(1);
        assertThat(count("select count(*) from parking_orders where type = 'EXTENSION'")).isEqualTo(1);
        assertThat(count("select count(*) from parking_orders where type = 'EXTENSION' and status in"
                + " ('CREATED', 'PENDING_PAYMENT')")).isEqualTo(1);
    }

    private List<CheckoutResponse> runConcurrently(java.util.concurrent.Callable<CheckoutResponse> task)
            throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        try {
            List<Future<CheckoutResponse>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<CheckoutResponse> responses = new ArrayList<>();
            for (Future<CheckoutResponse> future : futures) {
                responses.add(future.get(30, TimeUnit.SECONDS));
            }
            return responses;
        } finally {
            executor.shutdownNow();
        }
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
