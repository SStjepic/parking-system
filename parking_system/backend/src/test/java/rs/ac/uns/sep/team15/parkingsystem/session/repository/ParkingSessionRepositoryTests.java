package rs.ac.uns.sep.team15.parkingsystem.session.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;
import rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus;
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
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("startTime"), Sort.Order.desc("id"));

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

    @Test
    void historyIncludesSessionEndingExactlyNowAndActiveExcludesIt() {
        UUID endsNow = insert(car, "ACTIVE", T10, T11);
        UUID live = insert(car, "ACTIVE", T11, T12);

        assertThat(historyIds(T11)).containsExactly(endsNow);
        assertThat(sessions.findByUserIdAndStatusAndEndTimeAfterOrderByEndTimeAsc(userId, SessionStatus.ACTIVE, T11))
                .extracting(ParkingSession::getId).containsExactly(live);
    }

    @Test
    void historyExcludesSessionsWithoutPaidTimeAndOtherUsers() {
        insert(car, "PENDING_PAYMENT", null, null);
        insert(car, "CANCELLED", null, null);
        UUID otherUser = TestUsers.create(users).id();
        UUID otherCar = TestVehicles.create(vehicles, otherUser);
        vehicles.flush();
        TestSessions.insertSession(jdbc, otherUser, otherCar, GREEN, "EXPIRED", T10, T11);

        assertThat(historyIds(T12)).isEmpty();
    }

    @Test
    void historyIsNewestFirstWithCount() {
        UUID oldest = insert(car, "EXPIRED", T10.minusSeconds(7200), T10.minusSeconds(3600));
        UUID middle = insert(car, "EXPIRED", T10, T11);
        UUID newest = insert(car, "ACTIVE", T11, T12);

        Page<ParkingSession> first = sessions.findHistory(userId, T12, PageRequest.of(0, 2, NEWEST_FIRST));
        Page<ParkingSession> second = sessions.findHistory(userId, T12, PageRequest.of(1, 2, NEWEST_FIRST));

        assertThat(first.getContent()).extracting(ParkingSession::getId).containsExactly(newest, middle);
        assertThat(second.getContent()).extracting(ParkingSession::getId).containsExactly(oldest);
        assertThat(first.getTotalElements()).isEqualTo(3);
    }

    private List<UUID> historyIds(Instant now) {
        return sessions.findHistory(userId, now, PageRequest.of(0, 50, NEWEST_FIRST)).map(ParkingSession::getId)
                .getContent();
    }

    private UUID insert(UUID vehicleId, String status, Instant start, Instant end) {
        return TestSessions.insertSession(jdbc, userId, vehicleId, GREEN, status, start, end);
    }
}
