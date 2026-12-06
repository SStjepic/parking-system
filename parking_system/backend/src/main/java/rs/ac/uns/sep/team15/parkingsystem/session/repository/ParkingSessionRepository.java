package rs.ac.uns.sep.team15.parkingsystem.session.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;
import rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus;

public interface ParkingSessionRepository extends JpaRepository<ParkingSession, UUID> {

    /** ADR 0010: a session is active only while {@code status = ACTIVE} and {@code endTime > now}. */
    boolean existsByVehicleIdAndStatusAndEndTimeAfter(UUID vehicleId, SessionStatus status, Instant now);

    /** ADR 0017: another session of the vehicle held paid time in {@code [start, end)}. */
    @Query("""
            select count(s) > 0 from ParkingSession s
            where s.vehicle.id = :vehicleId
              and s.status in (rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus.ACTIVE,
                               rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus.EXPIRED)
              and s.startTime < :end and s.endTime > :start
            """)
    boolean existsOverlap(UUID vehicleId, Instant start, Instant end);
}
