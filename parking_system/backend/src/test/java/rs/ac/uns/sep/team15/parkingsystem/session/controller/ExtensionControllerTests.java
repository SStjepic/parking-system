package rs.ac.uns.sep.team15.parkingsystem.session.controller;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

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
import org.springframework.test.web.servlet.ResultActions;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderType;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingOrder;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingOrderRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingSessionRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
class ExtensionControllerTests {

    private static final Instant NOW = Instant.parse("2027-01-18T16:30:00Z");
    private static final UUID GREEN = UUID.fromString("a0000000-0000-4000-8000-000000000003");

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
    private JdbcTemplate jdbc;

    @MockitoBean
    private PspClient pspClient;

    private TestUser alice;
    private TestUser bob;
    private UUID car;
    private UUID bobCar;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        alice = TestUsers.create(users);
        bob = TestUsers.create(users);
        car = TestVehicles.create(vehicles, alice.id());
        bobCar = TestVehicles.create(vehicles, bob.id());
        when(pspClient.initTransaction(any(), any(), any()))
                .thenAnswer(invocation -> TestPsp.created(invocation.getArgument(0)));
    }

    @AfterEach
    void tearDown() {
        TestSessions.deleteAll(jdbc);
    }

    @Test
    void extensionQuoteUsesCurrentEndTimeForTariffAndDoesNotSaveAnything() throws Exception {
        UUID sessionId = activeSession(alice.id(), car, GREEN);
        Instant endTime = NOW.plusSeconds(1800);

        quoteExtension(alice, sessionId, 60)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zoneId").value(GREEN.toString()))
                .andExpect(jsonPath("$.durationMin").value(60))
                .andExpect(jsonPath("$.price.amount").value("70.00"))
                .andExpect(jsonPath("$.startsAt").value(endTime.toString()));

        assertThat(orders.count()).isZero();
        verifyNoInteractions(pspClient);
    }

    @Test
    void extensionQuoteRejectsDisabledZoneAndInvalidDuration() throws Exception {
        UUID redSession = activeSession(alice.id(), car, UUID.fromString("a0000000-0000-4000-8000-000000000001"));
        quoteExtension(alice, redSession, 60).andExpect(status().isBadRequest());

        UUID greenSession = activeSession(alice.id(), car, GREEN);
        quoteExtension(alice, greenSession, 240).andExpect(status().isBadRequest());

        assertThat(orders.count()).isZero();
        verifyNoInteractions(pspClient);
    }

    @Test
    void extensionQuoteHidesAnotherUsersSession() throws Exception {
        UUID sessionId = activeSession(bob.id(), bobCar, GREEN);

        quoteExtension(alice, sessionId, 60).andExpect(status().isNotFound());
    }

    @Test
    void extensionQuoteRequiresLoginAndCsrf() throws Exception {
        UUID sessionId = activeSession(alice.id(), car, GREEN);
        String body = "{\"durationMin\":60}";

        mvc.perform(post("/api/sessions/{id}/extension-quotes", sessionId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/sessions/{id}/extension-quotes", sessionId).with(alice.login())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    void acceptsExtensionCheckoutForOwnedActiveSession() throws Exception {
        UUID sessionId = activeSession(alice.id(), car, GREEN);

        extension(alice, sessionId, request(60, "70.00", UUID.randomUUID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value(sessionId.toString()))
                .andExpect(jsonPath("$.orderStatus").value("PENDING_PAYMENT"));

        List<ParkingOrder> sessionOrders = orders.findBySessionIdOrderByCreatedAtAscIdAsc(sessionId);
        assertThat(sessionOrders).singleElement().satisfies(order -> {
            assertThat(order.getType()).isEqualTo(OrderType.EXTENSION);
            assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
            assertThat(order.getDurationMin()).isEqualTo(60);
            assertThat(order.getAmount()).isEqualTo(new Money(new BigDecimal("70.00"), "RSD"));
        });
        assertThat(sessions.findById(sessionId).orElseThrow().getEndTime()).isEqualTo(NOW.plusSeconds(1800));
    }

    @Test
    void sameKeyReusesOrderAndRejectsChangedDetails() throws Exception {
        UUID sessionId = activeSession(alice.id(), car, GREEN);
        UUID key = UUID.randomUUID();
        String body = request(60, "70.00", key);

        String first = extension(alice, sessionId, body).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String repeated = extension(alice, sessionId, body).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        extension(alice, sessionId, request(60, "71.00", key))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This checkout was already started with different details"));

        assertThat(repeated).isEqualTo(first);
        assertThat(orders.findBySessionIdOrderByCreatedAtAscIdAsc(sessionId)).hasSize(1);
        verify(pspClient, times(2)).initTransaction(any(), any(), any());
    }

    @Test
    void rejectsExtensionForAnotherUsersSession() throws Exception {
        UUID sessionId = activeSession(bob.id(), bobCar, GREEN);

        extension(alice, sessionId, request(60, "70.00", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Session not found"));
    }

    @Test
    void rejectsDisabledZoneInvalidDurationAndChangedPrice() throws Exception {
        UUID redSession = activeSession(alice.id(), car, UUID.fromString("a0000000-0000-4000-8000-000000000001"));
        extension(alice, redSession, request(60, "150.00", UUID.randomUUID()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Extensions are not allowed in this zone"));

        UUID greenSession = activeSession(alice.id(), car, GREEN);
        extension(alice, greenSession, request(240, "280.00", UUID.randomUUID()))
                .andExpect(status().isBadRequest());
        extension(alice, greenSession, request(60, "100.00", UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.price.amount").value("70.00"));
        assertThat(orders.count()).isZero();
    }

    @Test
    void rejectsExpiredSessionPendingExtensionAndReachedLimit() throws Exception {
        UUID endedSession = TestSessions.insertSession(jdbc, alice.id(), car, GREEN, "ACTIVE",
                NOW.minusSeconds(3600), NOW);
        extension(alice, endedSession, request(60, "70.00", UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Only an active parking session can be extended"));

        UUID pendingSession = activeSession(alice.id(), car, GREEN);
        TestSessions.insertOrder(jdbc, pendingSession, alice.id(), "EXTENSION", "70.00", 60, NOW);
        extension(alice, pendingSession, request(60, "70.00", UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This session already has an unresolved extension order"));

        UUID limitedSession = activeSession(alice.id(), car, GREEN);
        for (int i = 0; i < 2; i++) {
            UUID merchantOrderId = TestSessions.insertOrder(jdbc, limitedSession, alice.id(), "EXTENSION",
                    "70.00", 60, NOW.minusSeconds(i + 1));
            TestSessions.setOrderStatus(jdbc, merchantOrderId, "PAID");
        }
        extension(alice, limitedSession, request(60, "70.00", UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The maximum number of extensions has been reached"));
    }

    @Test
    void extensionRequiresLoginAndCsrf() throws Exception {
        UUID sessionId = activeSession(alice.id(), car, GREEN);
        String body = request(60, "70.00", UUID.randomUUID());

        mvc.perform(post("/api/sessions/{id}/extensions", sessionId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/sessions/{id}/extensions", sessionId).with(alice.login())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        assertThat(orders.count()).isZero();
    }

    private UUID activeSession(UUID userId, UUID vehicleId, UUID zoneId) {
        return TestSessions.insertSession(jdbc, userId, vehicleId, zoneId, "ACTIVE",
                NOW.minusSeconds(1800), NOW.plusSeconds(1800));
    }

    private ResultActions extension(TestUser user, UUID sessionId, String body) throws Exception {
        return mvc.perform(post("/api/sessions/{id}/extensions", sessionId).with(user.login()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions quoteExtension(TestUser user, UUID sessionId, int durationMin) throws Exception {
        return mvc.perform(post("/api/sessions/{id}/extension-quotes", sessionId).with(user.login()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"durationMin\":" + durationMin + "}"));
    }

    private static String request(int durationMin, String amount, UUID key) {
        return "{\"durationMin\":%d,\"expectedPrice\":{\"amount\":\"%s\",\"currency\":\"RSD\"},"
                .formatted(durationMin, amount) + "\"idempotencyKey\":\"%s\"}".formatted(key);
    }
}