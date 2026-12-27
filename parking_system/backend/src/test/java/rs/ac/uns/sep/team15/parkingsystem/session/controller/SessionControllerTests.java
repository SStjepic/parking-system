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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import rs.ac.uns.sep.team15.parkingsystem.support.MutableClock;
import rs.ac.uns.sep.team15.parkingsystem.support.TestClockConfig;
import rs.ac.uns.sep.team15.parkingsystem.support.TestSessions;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers.TestUser;
import rs.ac.uns.sep.team15.parkingsystem.support.TestVehicles;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.VehicleRepository;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class SessionControllerTests {

    private static final UUID GREEN = UUID.fromString("a0000000-0000-4000-8000-000000000003");
    private static final Instant NOW = Instant.parse("2027-01-18T12:00:00Z");
    private static final Duration HOUR = Duration.ofHours(1);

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

    private TestUser alice;
    private UUID car;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        alice = TestUsers.create(users);
        car = TestVehicles.create(vehicles, alice.id());
    }

    @AfterEach
    void tearDown() {
        TestSessions.deleteAll(jdbc);
    }

    @Test
    void activeListsOnlyOwnLiveSessions() throws Exception {
        UUID later = session(alice, car, "ACTIVE", NOW.minus(HOUR), NOW.plus(HOUR.multipliedBy(2)));
        UUID sooner = session(alice, TestVehicles.create(vehicles, alice.id()), "ACTIVE", NOW.minus(HOUR),
                NOW.plusSeconds(1));
        session(alice, car, "ACTIVE", NOW.minus(HOUR), NOW);
        session(alice, car, "ACTIVE", NOW.minus(HOUR.multipliedBy(2)), NOW.minus(HOUR));
        session(alice, car, "EXPIRED", NOW.minus(HOUR), NOW.plus(HOUR));
        session(alice, car, "CANCELLED", null, null);
        session(alice, car, "PENDING_PAYMENT", null, null);
        TestUser bob = TestUsers.create(users);
        session(bob, TestVehicles.create(vehicles, bob.id()), "ACTIVE", NOW.minus(HOUR), NOW.plus(HOUR));
        String plate = vehicles.findById(car).orElseThrow().getLicensePlate();

        mvc.perform(get("/api/sessions/active").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(contains(sooner.toString(), later.toString())))
                .andExpect(jsonPath("$[1].status").value("ACTIVE"))
                .andExpect(jsonPath("$[1].zoneName").value("Zelena zona"))
                .andExpect(jsonPath("$[1].licensePlate").value(plate))
                .andExpect(jsonPath("$[1].startTime").value("2027-01-18T11:00:00Z"))
                .andExpect(jsonPath("$[1].endTime").value("2027-01-18T14:00:00Z"));
    }

    @Test
    void historyIsOwnNewestFirstAndPaged() throws Exception {
        UUID oldest = ended(NOW.minus(HOUR.multipliedBy(5)));
        UUID middle = ended(NOW.minus(HOUR.multipliedBy(3)));
        UUID newest = ended(NOW.minus(HOUR.multipliedBy(2)));
        TestUser bob = TestUsers.create(users);
        session(bob, TestVehicles.create(vehicles, bob.id()), "EXPIRED", NOW.minus(HOUR), NOW);

        mvc.perform(get("/api/sessions/history").param("size", "2").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id").value(contains(newest.toString(), middle.toString())))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/sessions/history").param("size", "2").param("page", "1").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id").value(contains(oldest.toString())));
    }

    @Test
    void historyHidesCancelledAndPending() throws Exception {
        session(alice, car, "CANCELLED", null, null);
        session(alice, car, "PENDING_PAYMENT", null, null);
        session(alice, car, "ACTIVE", NOW.minus(HOUR), NOW.plus(HOUR));

        mvc.perform(get("/api/sessions/history").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void historyShowsEndedActiveAsExpired() throws Exception {
        UUID id = session(alice, car, "ACTIVE", NOW.minus(HOUR), NOW);

        mvc.perform(get("/api/sessions/history").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(id.toString()))
                .andExpect(jsonPath("$.items[0].status").value("EXPIRED"));
        mvc.perform(get("/api/sessions/{id}", id).with(alice.login()))
                .andExpect(jsonPath("$.status").value("EXPIRED"));
    }

    @Test
    void historyPageSizeIsBounded() throws Exception {
        ended(NOW.minus(HOUR.multipliedBy(2)));

        mvc.perform(get("/api/sessions/history").param("size", "1000").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(50));
        mvc.perform(get("/api/sessions/history").param("page", "-1").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    void clientSortIsIgnored() throws Exception {
        UUID older = ended(NOW.minus(HOUR.multipliedBy(3)));
        UUID newer = ended(NOW.minus(HOUR.multipliedBy(2)));

        mvc.perform(get("/api/sessions/history").param("sort", "user.passwordHash,asc").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id").value(contains(newer.toString(), older.toString())));
    }

    @Test
    void deletedVehicleStillShownInHistory() throws Exception {
        UUID id = ended(NOW.minus(HOUR.multipliedBy(2)));
        String plate = vehicles.findById(car).orElseThrow().getLicensePlate();
        jdbc.update("update vehicles set deleted = true where id = ?", car);

        mvc.perform(get("/api/sessions/history").with(alice.login()))
                .andExpect(jsonPath("$.items[0].id").value(id.toString()))
                .andExpect(jsonPath("$.items[0].licensePlate").value(plate));
    }

    @Test
    void detailShowsOrdersOldestFirst() throws Exception {
        UUID id = session(alice, car, "ACTIVE", NOW.minus(HOUR), NOW.plus(HOUR));
        UUID initial = TestSessions.insertOrder(jdbc, id, alice.id(), "INITIAL", "100.00", 60,
                NOW.minus(HOUR.plusMinutes(1)));
        TestSessions.setOrderStatus(jdbc, initial, "PAID");
        jdbc.update("update parking_orders set psp_transaction_id = 'psp-1' where merchant_order_id = ?", initial);
        UUID extension = TestSessions.insertOrder(jdbc, id, alice.id(), "EXTENSION", "70.00", 60, NOW);
        String plate = vehicles.findById(car).orElseThrow().getLicensePlate();

        mvc.perform(get("/api/sessions/{id}", id).with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.zoneName").value("Zelena zona"))
                .andExpect(jsonPath("$.zoneAddress").value(nullValue()))
                .andExpect(jsonPath("$.licensePlate").value(plate))
                .andExpect(jsonPath("$.startTime").value("2027-01-18T11:00:00Z"))
                .andExpect(jsonPath("$.endTime").value("2027-01-18T13:00:00Z"))
                .andExpect(jsonPath("$.orders[*].merchantOrderId")
                        .value(contains(initial.toString(), extension.toString())))
                .andExpect(jsonPath("$.orders[0].type").value("INITIAL"))
                .andExpect(jsonPath("$.orders[0].status").value("PAID"))
                .andExpect(jsonPath("$.orders[0].amount.amount").value("100.00"))
                .andExpect(jsonPath("$.orders[0].amount.currency").value("RSD"))
                .andExpect(jsonPath("$.orders[0].pspTransactionId").value("psp-1"))
                .andExpect(jsonPath("$.orders[0].paidAt").value("2027-01-18T10:59:00Z"))
                .andExpect(jsonPath("$.orders[0].sessionId").value(id.toString()))
                .andExpect(jsonPath("$.orders[1].type").value("EXTENSION"))
                .andExpect(jsonPath("$.orders[1].status").value("CREATED"))
                .andExpect(jsonPath("$.orders[1].pspTransactionId").value(nullValue()));
    }

    @Test
    void otherUsersSessionIs404() throws Exception {
        UUID id = session(alice, car, "ACTIVE", NOW.minus(HOUR), NOW.plus(HOUR));
        TestUser bob = TestUsers.create(users);

        mvc.perform(get("/api/sessions/{id}", id).with(bob.login()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Session not found"));
    }

    @Test
    void unknownSessionIs404() throws Exception {
        mvc.perform(get("/api/sessions/{id}", UUID.randomUUID()).with(alice.login()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/sessions/not-a-uuid").with(alice.login())).andExpect(status().isBadRequest());
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(get("/api/sessions/active")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/sessions/history")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/sessions/{id}", UUID.randomUUID())).andExpect(status().isUnauthorized());
    }

    private UUID ended(Instant end) {
        return session(alice, car, "EXPIRED", end.minus(HOUR), end);
    }

    private UUID session(TestUser user, UUID vehicleId, String status, Instant start, Instant end) {
        return TestSessions.insertSession(jdbc, user.id(), vehicleId, GREEN, status, start, end);
    }
}
