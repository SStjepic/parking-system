package rs.ac.uns.sep.team15.parkingsystem.session.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;
import rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus;

/** {@code orders} oldest first. */
public record SessionDetailResponse(
        UUID id,
        SessionStatus status,
        String zoneName,
        String zoneAddress,
        String licensePlate,
        Instant startTime,
        Instant endTime,
        Instant createdAt,
        List<PaymentResponse> orders
) {

    public static SessionDetailResponse of(ParkingSession session, List<PaymentResponse> orders, Instant now) {
        return new SessionDetailResponse(session.getId(), session.displayStatus(now), session.getZone().getName(),
                session.getZone().getAddress(), session.getVehicle().getLicensePlate(), session.getStartTime(),
                session.getEndTime(), session.getCreatedAt(), orders);
    }
}
