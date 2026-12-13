package rs.ac.uns.sep.team15.parkingsystem.session.repository;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import rs.ac.uns.sep.team15.parkingsystem.support.TestSessions;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers;
import rs.ac.uns.sep.team15.parkingsystem.support.TestVehicles;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.VehicleRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ParkingSessionRepositoryTests {

    private static final UUID GREEN = UUID.fromString("a0000000-0000-4000-8000-000000000003");
    private static final Instant T10 = Instant.parse("2027-01-18T10:00:00Z");
    private static final Instant T11 = Instant.parse("2027-01-18T11:00:00Z");
    private static final Instant T12 = Instant.parse("2027-01-18T12:00:00Z");

    @Autowired
    private ParkingSessionRepository sessions;

    @Autowired
    private UserRepository users;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID userId;
    private UUID car;

    @BeforeEach
    void setUp() {
        userId = TestUsers.create(users).id();
        car = TestVehicles.create(vehicles, userId);
        vehicles.flush(); // the JDBC inserts below need the user and vehicle rows
    }

    @Test
    void backToBackSessionsDoNotOverlap() {
        insert(car, "ACTIVE", T10, T11);

        assertThat(sessions.existsOverlap(car, T11, T12)).isFalse();
        assertThat(sessions.existsOverlap(car, T10.minusSeconds(3600), T10)).isFalse();
    }

    @Test
    void oneMinuteOfSharedTimeOverlaps() {
        insert(car, "ACTIVE", T10, T11);

        assertThat(sessions.existsOverlap(car, T11.minusSeconds(60), T12)).isTrue();
        assertThat(sessions.existsOverlap(car, T10.minusSeconds(3600), T10.plusSeconds(60))).isTrue();
        assertThat(sessions.existsOverlap(car, T10.plusSeconds(60), T11.minusSeconds(60))).isTrue();
    }

    @Test
    void expiredSessionCounts() {
        insert(car, "EXPIRED", T10, T11);

        assertThat(sessions.existsOverlap(car, T10, T12)).isTrue();
    }

    @Test
    void sessionsWithoutPaidTimeAndOtherVehiclesDoNotCount() {
        insert(car, "PENDING_PAYMENT", null, null);
        insert(car, "CANCELLED", null, null);
        UUID otherCar = TestVehicles.create(vehicles, userId);
        vehicles.flush();
        insert(otherCar, "ACTIVE", T10, T12);

        assertThat(sessions.existsOverlap(car, T10, T12)).isFalse();
    }

    private void insert(UUID vehicleId, String status, Instant start, Instant end) {
        TestSessions.insertSession(jdbc, userId, vehicleId, GREEN, status, start, end);
    }
}
