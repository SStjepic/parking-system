package rs.ac.uns.sep.team15.parkingsystem.session.controller;

import java.time.Duration;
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

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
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
                .andExpect(jsonPath("$.session.zoneName").value("Zelena zona"))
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

    @Test
    void listIsOwnNewestFirstAndPaged() throws Exception {
        UUID first = checkout();
        clock.advance(Duration.ofMinutes(1));
        UUID second = checkout();
        clock.advance(Duration.ofMinutes(1));
        UUID third = checkout();
        TestSessions.setOrderStatus(jdbc, first, "CANCELLED");
        TestSessions.setOrderStatus(jdbc, second, "FAILED");
        TestUser bob = TestUsers.create(users);
        UUID bobsCar = TestVehicles.create(vehicles, bob.id());
        checkout(bob, bobsCar);
        UUID sessionId = jdbc.queryForObject("select session_id from parking_orders where merchant_order_id = ?",
                UUID.class, third);
        String plate = vehicles.findById(car).orElseThrow().getLicensePlate();

        mvc.perform(get("/api/orders").param("size", "2").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].merchantOrderId").value(contains(third.toString(), second.toString())))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].type").value("INITIAL"))
                .andExpect(jsonPath("$.items[0].status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.items[0].amount.amount").value("100.00"))
                .andExpect(jsonPath("$.items[0].amount.currency").value("RSD"))
                .andExpect(jsonPath("$.items[0].durationMin").value(60))
                .andExpect(jsonPath("$.items[0].createdAt").value("2027-01-18T16:32:00Z"))
                .andExpect(jsonPath("$.items[0].paidAt").value(nullValue()))
                .andExpect(jsonPath("$.items[0].pspTransactionId").value("psp-" + third))
                .andExpect(jsonPath("$.items[0].sessionId").value(sessionId.toString()))
                .andExpect(jsonPath("$.items[0].zoneName").value("Zelena zona"))
                .andExpect(jsonPath("$.items[0].licensePlate").value(plate))
                .andExpect(jsonPath("$.items[1].status").value("FAILED"));
        mvc.perform(get("/api/orders").param("size", "2").param("page", "1").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].merchantOrderId").value(contains(first.toString())))
                .andExpect(jsonPath("$.items[0].status").value("CANCELLED"));
    }

    @Test
    void listPageSizeIsBounded() throws Exception {
        checkout();

        mvc.perform(get("/api/orders").param("size", "1000").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(50));
        mvc.perform(get("/api/orders").param("page", "-1").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    void listIgnoresClientSort() throws Exception {
        UUID older = checkout();
        clock.advance(Duration.ofMinutes(1));
        UUID newer = checkout();

        mvc.perform(get("/api/orders").param("sort", "user.passwordHash,asc").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].merchantOrderId").value(contains(newer.toString(), older.toString())));
    }

    @Test
    void listRequiresLogin() throws Exception {
        mvc.perform(get("/api/orders")).andExpect(status().isUnauthorized());
    }

    private UUID checkout() throws Exception {
        return checkout(alice, car);
    }

    private UUID checkout(TestUser user, UUID vehicleId) throws Exception {
        String json = mvc.perform(post("/api/sessions").with(user.login()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"zoneId\":\"a0000000-0000-4000-8000-000000000003\",\"vehicleId\":\"%s\",\"durationMin\":60,\"expectedPrice\":{\"amount\":\"100.00\",\"currency\":\"RSD\"},\"idempotencyKey\":\"%s\"}"
                                .formatted(vehicleId, UUID.randomUUID())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(json, "$.merchantOrderId"));
    }
}
