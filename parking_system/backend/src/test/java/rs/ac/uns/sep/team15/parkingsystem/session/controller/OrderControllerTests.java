package rs.ac.uns.sep.team15.parkingsystem.session.controller;

import java.time.Instant;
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

import com.jayway.jsonpath.JsonPath;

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

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class OrderControllerTests {

    private static final Instant MON_17_30 = Instant.parse("2027-01-18T16:30:00Z");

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
    void pendingOrderHasNoPaidAtOrTimes() throws Exception {
        UUID m = checkout();

        mvc.perform(get("/api/orders/{id}", m).with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchantOrderId").value(m.toString()))
                .andExpect(jsonPath("$.type").value("INITIAL"))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.amount.amount").value("100.00"))
                .andExpect(jsonPath("$.amount.currency").value("RSD"))
                .andExpect(jsonPath("$.durationMin").value(60))
                .andExpect(jsonPath("$.paidAt").value(nullValue()))
                .andExpect(jsonPath("$.session.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.session.startTime").value(nullValue()))
                .andExpect(jsonPath("$.session.zoneName").value("Green zone"))
                .andExpect(jsonPath("$.pspTransactionId").doesNotExist());
    }

    @Test
    void returnsOwnOrderWithSession() throws Exception {
        UUID m = checkout();
        TestSessions.setOrderStatus(jdbc, m, "PAID");
        UUID sessionId = jdbc.queryForObject("select session_id from parking_orders where merchant_order_id = ?",
                UUID.class, m);
        TestSessions.activateSession(jdbc, sessionId, MON_17_30, MON_17_30.plusSeconds(3600));
        String plate = vehicles.findById(car).orElseThrow().getLicensePlate();

        mvc.perform(get("/api/orders/{id}", m).with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.paidAt").value("2027-01-18T16:30:00Z"))
                .andExpect(jsonPath("$.session.id").value(sessionId.toString()))
                .andExpect(jsonPath("$.session.status").value("ACTIVE"))
                .andExpect(jsonPath("$.session.startTime").value("2027-01-18T16:30:00Z"))
                .andExpect(jsonPath("$.session.endTime").value("2027-01-18T17:30:00Z"))
                .andExpect(jsonPath("$.session.licensePlate").value(plate));
    }

    @Test
    void otherUsersOrderIs404() throws Exception {
        UUID m = checkout();
        TestUser bob = TestUsers.create(users);

        mvc.perform(get("/api/orders/{id}", m).with(bob.login())).andExpect(status().isNotFound());
    }

    @Test
    void unknownOrMalformedIdIsNotFound() throws Exception {
        mvc.perform(get("/api/orders/{id}", UUID.randomUUID()).with(alice.login())).andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/not-a-uuid").with(alice.login())).andExpect(status().isBadRequest());
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(get("/api/orders/{id}", checkout())).andExpect(status().isUnauthorized());
    }

    private UUID checkout() throws Exception {
        String json = mvc.perform(post("/api/sessions").with(alice.login()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"zoneId\":\"a0000000-0000-4000-8000-000000000003\",\"vehicleId\":\"%s\",\"durationMin\":60,\"expectedPrice\":{\"amount\":\"100.00\",\"currency\":\"RSD\"},\"idempotencyKey\":\"%s\"}"
                                .formatted(car, UUID.randomUUID())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(json, "$.merchantOrderId"));
    }
}
