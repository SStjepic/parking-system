package rs.ac.uns.sep.team15.parkingsystem.session.controller;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.jayway.jsonpath.JsonPath;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.InternalServerErrorException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.ServiceUnavailableException;
import rs.ac.uns.sep.team15.parkingsystem.support.MutableClock;
import rs.ac.uns.sep.team15.parkingsystem.support.TestClockConfig;
import rs.ac.uns.sep.team15.parkingsystem.support.TestPsp;
import rs.ac.uns.sep.team15.parkingsystem.support.TestSessions;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers.TestUser;
import rs.ac.uns.sep.team15.parkingsystem.support.TestVehicles;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.VehicleRepository;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspClient;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspTransaction;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspTransactionStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderType;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingOrder;
import rs.ac.uns.sep.team15.parkingsystem.session.model.StatusHistory;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingOrderRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.StatusHistoryRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.service.CheckoutService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class CheckoutControllerTests {

    // Monday 17:30 in Belgrade (UTC+1): Green charges 100/h until 18:00, 70/h after.
    private static final Instant MON_17_30 = Instant.parse("2027-01-18T16:30:00Z");
    private static final String GREEN = "a0000000-0000-4000-8000-000000000003";
    private static final String RED = "a0000000-0000-4000-8000-000000000001";
    private static final String INACTIVE_ZONE = "a0000000-0000-4000-8000-0000000000ff";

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
    private StatusHistoryRepository history;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private PspClient pspClient;

    private TestUser alice;
    private TestUser bob;
    private UUID aliceCar;

    @BeforeEach
    void setUp() {
        clock.set(MON_17_30);
        alice = TestUsers.create(users);
        bob = TestUsers.create(users);
        aliceCar = TestVehicles.create(vehicles, alice.id());
        when(pspClient.initTransaction(any(), any(), any())).thenAnswer(invocation -> TestPsp.created(invocation.getArgument(0)));
    }

    @AfterEach
    void tearDown() {
        TestSessions.deleteAll(jdbc);
        jdbc.update("delete from parking_zones where id = ?", UUID.fromString(INACTIVE_ZONE));
    }

    @Test
    void createsPendingSessionAndOrder() throws Exception {
        String json = checkout(alice, request(GREEN, aliceCar, 180, "300.00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderStatus").value("PENDING_PAYMENT"))
                .andReturn().getResponse().getContentAsString();

        UUID merchantOrderId = UUID.fromString(JsonPath.read(json, "$.merchantOrderId"));
        ParkingOrder order = onlyOrder(alice);
        assertThat(order.getMerchantOrderId()).isEqualTo(merchantOrderId);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(order.getPspTransactionId()).isEqualTo("psp-" + merchantOrderId);
        assertThat(order.getType()).isEqualTo(OrderType.INITIAL);
        assertThat(order.getDurationMin()).isEqualTo(180);
        assertThat(order.getAmount()).isEqualTo(rsd("300.00"));
        assertThat(order.getCreatedAt()).isEqualTo(MON_17_30);
        assertThat(JsonPath.<String>read(json, "$.paymentUrl")).isEqualTo("http://localhost:5173/pay/" + merchantOrderId);
        assertThat(JsonPath.<String>read(json, "$.sessionId")).isEqualTo(sessionIdOf(order).toString());

        Map<String, Object> session = jdbc.queryForMap("select * from parking_sessions where id = ?", sessionIdOf(order));
        assertThat(session.get("status")).isEqualTo("PENDING_PAYMENT");
        assertThat(session.get("user_id")).isEqualTo(alice.id());
        assertThat(session.get("vehicle_id")).isEqualTo(aliceCar);
        assertThat(session.get("zone_id")).isEqualTo(UUID.fromString(GREEN));
        assertThat(session.get("start_time")).isNull();
        verify(pspClient).initTransaction(merchantOrderId, rsd("300.00"), MON_17_30);
    }

    @Test
    void merchantOrderIdIsRandomAndNotTheOrderId() throws Exception {
        UUID first = merchantOrderIdOf(checkout(alice, request(GREEN, aliceCar, 60, "100.00")));
        UUID second = merchantOrderIdOf(checkout(alice, request(GREEN, aliceCar, 60, "100.00")));

        assertThat(first).isNotEqualTo(second);
        for (UUID merchantOrderId : List.of(first, second)) {
            assertThat(merchantOrderId.version()).isEqualTo(4);
            UUID id = jdbc.queryForObject("select id from parking_orders where merchant_order_id = ?", UUID.class,
                    merchantOrderId);
            assertThat(id).isNotEqualTo(merchantOrderId);
        }
    }

    @Test
    void rejectsDurationOutsideZoneRange() throws Exception {
        checkout(alice, request(GREEN, aliceCar, 240, "400.00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Duration must be between 1 and 3 hours in this zone"));
        checkout(alice, request(RED, aliceCar, 120, "300.00")).andExpect(status().isBadRequest());
        assertNothingCreated();
    }

    @Test
    void rejectsDurationThatIsNotWholeHours() throws Exception {
        checkout(alice, request(GREEN, aliceCar, 90, "150.00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Duration must be a whole number of hours"));
        assertNothingCreated();
    }

    @Test
    void rejectsStartOutsideChargingHours() throws Exception {
        clock.set(Instant.parse("2027-01-17T10:00:00Z")); // Sunday

        checkout(alice, request(GREEN, aliceCar, 60, "100.00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Parking is free in this zone at this time"));
        assertNothingCreated();
    }

    @Test
    void inactiveOrUnknownZoneIs404() throws Exception {
        jdbc.update("insert into parking_zones (id, name, type, active, min_duration_min, max_duration_min,"
                        + " charging_from, charging_to, charging_days, extension_allowed, max_extensions)"
                        + " values (?, 'Closed zone', 'ZONE', FALSE, 60, 60, TIME '07:00', TIME '21:00', 'MONDAY', FALSE, 0)",
                UUID.fromString(INACTIVE_ZONE));

        for (String zone : List.of(INACTIVE_ZONE, UUID.randomUUID().toString())) {
            checkout(alice, request(zone, aliceCar, 60, "100.00"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Zone not found"));
        }
        assertNothingCreated();
    }

    @Test
    void otherUsersVehicleIs404() throws Exception {
        UUID bobCar = TestVehicles.create(vehicles, bob.id());

        checkout(alice, request(GREEN, bobCar, 60, "100.00"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Vehicle not found"));
        checkout(alice, request(GREEN, UUID.randomUUID(), 60, "100.00")).andExpect(status().isNotFound());
        assertNothingCreated();
    }

    @Test
    void deletedVehicleIs404() throws Exception {
        jdbc.update("update vehicles set deleted = TRUE where id = ?", aliceCar);

        checkout(alice, request(GREEN, aliceCar, 60, "100.00"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Vehicle not found"));
        assertNothingCreated();
    }

    @Test
    void rejectsMissingFields() throws Exception {
        checkout(alice, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.zoneId").exists())
                .andExpect(jsonPath("$.errors.vehicleId").exists())
                .andExpect(jsonPath("$.errors.durationMin").exists())
                .andExpect(jsonPath("$.errors.expectedPrice").exists())
                .andExpect(jsonPath("$.errors.idempotencyKey").exists());
        checkout(alice, request(GREEN, aliceCar, 0, "100.00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.durationMin").exists());
        assertNothingCreated();
    }

    @Test
    void rejectsInvalidExpectedPrice() throws Exception {
        checkout(alice, request(GREEN, aliceCar, 60, "100.00").replace("\"100.00\"", "\"1.234\""))
                .andExpect(status().isBadRequest());
        checkout(alice, request(GREEN, aliceCar, 60, "100.00").replace("\"RSD\"", "\"XYZ\""))
                .andExpect(status().isBadRequest());
        assertNothingCreated();
    }

    @Test
    void idempotencyKeyMustBeUuid() throws Exception {
        String valid = request(GREEN, aliceCar, 60, "100.00");
        checkout(alice, valid.replaceFirst("\"idempotencyKey\":\"[^\"]+\"", "\"idempotencyKey\":\"abc\""))
                .andExpect(status().isBadRequest());
        checkout(alice, valid.replaceFirst(",\"idempotencyKey\":\"[^\"]+\"", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.idempotencyKey").exists());
        assertNothingCreated();
    }

    @Test
    void priceChangedReturns409WithCurrentPrice() throws Exception {
        for (String expected : List.of("\"amount\":\"200.00\",\"currency\":\"RSD\"",
                "\"amount\":\"300.00\",\"currency\":\"EUR\"")) {
            checkout(alice, request(GREEN, aliceCar, 180, "300.00")
                    .replace("\"amount\":\"300.00\",\"currency\":\"RSD\"", expected))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(409))
                    .andExpect(jsonPath("$.price.amount").value("300.00"))
                    .andExpect(jsonPath("$.price.currency").value("RSD"));
        }
        assertNothingCreated();
    }

    @Test
    void activeSessionBlocks() throws Exception {
        TestSessions.insertSession(jdbc, alice.id(), aliceCar, UUID.fromString(GREEN), "ACTIVE",
                MON_17_30.minusSeconds(600), MON_17_30.plusSeconds(1));

        checkout(alice, request(GREEN, aliceCar, 60, "100.00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(CheckoutService.ACTIVE_SESSION))
                .andExpect(jsonPath("$.price").doesNotExist());
        assertThat(orders.count()).isZero();
        verifyNoInteractions(pspClient);
    }

    @Test
    void expiredButNotYetJobbedSessionDoesNotBlock() throws Exception {
        TestSessions.insertSession(jdbc, alice.id(), aliceCar, UUID.fromString(GREEN), "ACTIVE",
                MON_17_30.minusSeconds(3600), MON_17_30);

        checkout(alice, request(GREEN, aliceCar, 60, "100.00")).andExpect(status().isOk());
    }

    @Test
    void pendingSessionDoesNotBlock() throws Exception {
        checkout(alice, request(GREEN, aliceCar, 60, "100.00")).andExpect(status().isOk());
        checkout(alice, request(GREEN, aliceCar, 60, "100.00")).andExpect(status().isOk());

        assertThat(orders.count()).isEqualTo(2);
    }

    @Test
    void sameKeyTwiceReusesOrder() throws Exception {
        String body = request(GREEN, aliceCar, 180, "300.00");

        String first = checkout(alice, body).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String second = checkout(alice, body).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(second).isEqualTo(first);
        ParkingOrder order = onlyOrder(alice);
        verify(pspClient, times(2)).initTransaction(order.getMerchantOrderId(), rsd("300.00"), MON_17_30);
        assertThat(history.findByEntityTypeAndEntityIdOrderByChangedAtAscIdAsc("ORDER", order.getId())).hasSize(2);
        assertThat(jdbc.queryForObject("select count(*) from parking_sessions", Long.class)).isEqualTo(1);
    }

    @Test
    void sameKeyDifferentDetailsIs409() throws Exception {
        UUID key = UUID.randomUUID();
        UUID otherCar = TestVehicles.create(vehicles, alice.id());
        checkout(alice, request(GREEN, aliceCar, 120, "200.00", key)).andExpect(status().isOk());

        for (String changed : List.of(request(RED, aliceCar, 60, "150.00", key),
                request(GREEN, otherCar, 120, "200.00", key),
                request(GREEN, aliceCar, 60, "100.00", key))) {
            checkout(alice, changed)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(CheckoutService.KEY_REUSED));
        }

        ParkingOrder order = onlyOrder(alice);
        assertThat(order.getDurationMin()).isEqualTo(120);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        verify(pspClient, times(1)).initTransaction(any(), any(), any());
    }

    @Test
    void sameKeyOtherUserCreatesOwnOrder() throws Exception {
        UUID key = UUID.randomUUID();
        UUID bobCar = TestVehicles.create(vehicles, bob.id());

        UUID aliceOrder = merchantOrderIdOf(checkout(alice, request(GREEN, aliceCar, 60, "100.00", key)));
        UUID bobOrder = merchantOrderIdOf(checkout(bob, request(GREEN, bobCar, 60, "100.00", key)));

        assertThat(aliceOrder).isNotEqualTo(bobOrder);
        assertThat(onlyOrder(alice).getMerchantOrderId()).isEqualTo(aliceOrder);
        assertThat(onlyOrder(bob).getMerchantOrderId()).isEqualTo(bobOrder);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PAID", "FAILED", "CANCELLED"})
    void closedOrderReplayReturnsStateWithoutPspCall(String closed) throws Exception {
        String body = request(GREEN, aliceCar, 60, "100.00");
        UUID merchantOrderId = merchantOrderIdOf(checkout(alice, body));
        ParkingOrder order = onlyOrder(alice);
        TestSessions.setOrderStatus(jdbc, merchantOrderId, closed);
        if (closed.equals("PAID")) {
            TestSessions.activateSession(jdbc, sessionIdOf(order), MON_17_30, MON_17_30.plusSeconds(3600));
        } else {
            TestSessions.cancelSession(jdbc, sessionIdOf(order));
        }
        clearInvocations(pspClient);

        checkout(alice, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchantOrderId").value(merchantOrderId.toString()))
                .andExpect(jsonPath("$.orderStatus").value(closed))
                .andExpect(jsonPath("$.paymentUrl").isEmpty());
        verifyNoInteractions(pspClient);
    }

    @Test
    void retryAfterTariffBoundaryKeepsStoredPrice() throws Exception {
        clock.set(Instant.parse("2027-01-18T16:59:00Z")); // 17:59, 100/h
        UUID key = UUID.randomUUID();
        when(pspClient.initTransaction(any(), any(), any())).thenThrow(new ServiceUnavailableException("down"));
        checkout(alice, request(GREEN, aliceCar, 180, "300.00", key)).andExpect(status().isServiceUnavailable());

        clock.set(Instant.parse("2027-01-18T17:01:00Z")); // 18:01, now 70/h
        reset(pspClient);
        when(pspClient.initTransaction(any(), any(), any())).thenAnswer(invocation -> TestPsp.created(invocation.getArgument(0)));
        checkout(alice, request(GREEN, aliceCar, 180, "300.00", key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderStatus").value("PENDING_PAYMENT"));

        ParkingOrder order = onlyOrder(alice);
        verify(pspClient).initTransaction(order.getMerchantOrderId(), rsd("300.00"),
                Instant.parse("2027-01-18T16:59:00Z"));
    }

    @Test
    void pspUnavailableKeepsOrderCreated() throws Exception {
        String body = request(GREEN, aliceCar, 60, "100.00");
        when(pspClient.initTransaction(any(), any(), any())).thenThrow(new ServiceUnavailableException("down"));

        checkout(alice, body)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(503))
                .andExpect(jsonPath("$.message").value("Payment service unavailable, try again"));
        ParkingOrder order = onlyOrder(alice);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CREATED);
        assertThat(order.getPspTransactionId()).isNull();

        reset(pspClient);
        when(pspClient.initTransaction(any(), any(), any())).thenAnswer(invocation -> TestPsp.created(invocation.getArgument(0)));
        checkout(alice, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchantOrderId").value(order.getMerchantOrderId().toString()))
                .andExpect(jsonPath("$.orderStatus").value("PENDING_PAYMENT"));
        assertThat(onlyOrder(alice).getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    void pspMisconfigurationIs500AndKeepsOrderCreated() throws Exception {
        when(pspClient.initTransaction(any(), any(), any()))
                .thenThrow(new InternalServerErrorException("PSP_API_KEY is not set"));

        checkout(alice, request(GREEN, aliceCar, 60, "100.00"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Internal server error"));
        assertThat(onlyOrder(alice).getStatus()).isEqualTo(OrderStatus.CREATED);
    }

    @Test
    void noTransactionDuringPspCall() throws Exception {
        List<Boolean> transactionActive = new ArrayList<>();
        when(pspClient.initTransaction(any(), any(), any())).thenAnswer(invocation -> {
            transactionActive.add(TransactionSynchronizationManager.isActualTransactionActive());
            return TestPsp.created(invocation.getArgument(0));
        });

        checkout(alice, request(GREEN, aliceCar, 60, "100.00")).andExpect(status().isOk());

        assertThat(transactionActive).containsExactly(false);
    }

    @Test
    void writesStatusHistory() throws Exception {
        checkout(alice, request(GREEN, aliceCar, 60, "100.00")).andExpect(status().isOk());

        ParkingOrder order = onlyOrder(alice);
        assertThat(history.findByEntityTypeAndEntityIdOrderByChangedAtAscIdAsc("SESSION", sessionIdOf(order)))
                .extracting(StatusHistory::getOldStatus, StatusHistory::getNewStatus, StatusHistory::getReason,
                        row -> row.getActor().getId(), StatusHistory::getChangedAt)
                .containsExactly(tuple(null, "PENDING_PAYMENT", "CHECKOUT", alice.id(), MON_17_30));
        assertThat(history.findByEntityTypeAndEntityIdOrderByChangedAtAscIdAsc("ORDER", order.getId()))
                .extracting(StatusHistory::getOldStatus, StatusHistory::getNewStatus, StatusHistory::getReason,
                        row -> row.getActor().getId(), StatusHistory::getChangedAt)
                .containsExactlyInAnyOrder(
                        tuple(null, "CREATED", "CHECKOUT", alice.id(), MON_17_30),
                        tuple("CREATED", "PENDING_PAYMENT", "PSP_INIT", alice.id(), MON_17_30));
    }

    @Test
    void pspReturnsFinalTransactionReturnsStateWithoutUrl() throws Exception {
        when(pspClient.initTransaction(any(), any(), any())).thenAnswer(invocation ->
                new PspTransaction("psp-" + invocation.getArgument(0), PspTransactionStatus.SUCCESS, null));

        checkout(alice, request(GREEN, aliceCar, 60, "100.00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderStatus").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.paymentUrl").isEmpty());
        assertThat(onlyOrder(alice).getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    void differentPspTransactionIdOnRetryIs500() throws Exception {
        String body = request(GREEN, aliceCar, 60, "100.00");
        checkout(alice, body).andExpect(status().isOk());
        when(pspClient.initTransaction(any(), any(), any())).thenReturn(
                new PspTransaction("psp-other", PspTransactionStatus.CREATED, "http://localhost:5173/pay/other"));

        checkout(alice, body).andExpect(status().isInternalServerError());

        assertThat(onlyOrder(alice).getPspTransactionId()).startsWith("psp-").isNotEqualTo("psp-other");
    }

    @Test
    void checkoutRequiresLoginAndCsrf() throws Exception {
        String body = request(GREEN, aliceCar, 60, "100.00");
        mvc.perform(post("/api/sessions").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/sessions").with(alice.login()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        assertNothingCreated();
    }

    private ResultActions checkout(TestUser user, String json) throws Exception {
        return mvc.perform(post("/api/sessions").with(user.login()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String request(String zoneId, UUID vehicleId, int durationMin, String amount) {
        return request(zoneId, vehicleId, durationMin, amount, UUID.randomUUID());
    }

    static String request(String zoneId, UUID vehicleId, int durationMin, String amount, UUID key) {
        return "{\"zoneId\":\"%s\",\"vehicleId\":\"%s\",\"durationMin\":%d,\"expectedPrice\":{\"amount\":\"%s\",\"currency\":\"RSD\"},\"idempotencyKey\":\"%s\"}"
                .formatted(zoneId, vehicleId, durationMin, amount, key);
    }

    private static UUID merchantOrderIdOf(ResultActions result) throws Exception {
        String json = result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(json, "$.merchantOrderId"));
    }

    private ParkingOrder onlyOrder(TestUser user) {
        List<ParkingOrder> found = orders.findAll().stream().filter(o -> o.getUser().getId().equals(user.id())).toList();
        assertThat(found).hasSize(1);
        return found.getFirst();
    }

    private UUID sessionIdOf(ParkingOrder order) {
        return jdbc.queryForObject("select session_id from parking_orders where id = ?", UUID.class, order.getId());
    }

    private void assertNothingCreated() {
        assertThat(jdbc.queryForObject("select count(*) from parking_sessions", Long.class)).isZero();
        assertThat(orders.count()).isZero();
        assertThat(history.count()).isZero();
        verifyNoInteractions(pspClient);
    }

    private static Money rsd(String amount) {
        return new Money(new BigDecimal(amount), "RSD");
    }
}
