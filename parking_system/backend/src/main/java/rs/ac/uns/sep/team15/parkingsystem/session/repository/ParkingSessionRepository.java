package rs.ac.uns.sep.team15.parkingsystem.session.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;
import rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus;

public interface ParkingSessionRepository extends JpaRepository<ParkingSession, UUID> {

    /** ADR 0010: a session is active only while {@code status = ACTIVE} and {@code endTime > now}. */
    boolean existsByVehicleIdAndStatusAndEndTimeAfter(UUID vehicleId, SessionStatus status, Instant now);
}
