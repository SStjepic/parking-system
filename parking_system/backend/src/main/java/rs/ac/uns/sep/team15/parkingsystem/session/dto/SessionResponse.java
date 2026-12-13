package rs.ac.uns.sep.team15.parkingsystem.session.dto;

import java.time.Instant;
import java.util.UUID;

import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;
import rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus;

public record SessionResponse(
        UUID id,
        SessionStatus status,
        String zoneName,
        String licensePlate,
        Instant startTime,
        Instant endTime
) {

    public static SessionResponse of(ParkingSession session, Instant now) {
        return new SessionResponse(session.getId(), session.displayStatus(now), session.getZone().getName(),
                session.getVehicle().getLicensePlate(), session.getStartTime(), session.getEndTime());
    }
}
