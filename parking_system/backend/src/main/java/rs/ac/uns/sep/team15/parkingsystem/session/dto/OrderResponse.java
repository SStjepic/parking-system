package rs.ac.uns.sep.team15.parkingsystem.session.dto;

import java.time.Instant;
import java.util.UUID;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderType;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingOrder;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;
import rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus;

public record OrderResponse(
        UUID merchantOrderId,
        OrderType type,
        OrderStatus status,
        Money amount,
        int durationMin,
        Instant createdAt,
        Instant paidAt,
        Session session
) {

    public record Session(
            UUID id,
            SessionStatus status,
            Instant startTime,
            Instant endTime,
            String zoneName,
            String licensePlate
    ) {
    }

    public static OrderResponse of(ParkingOrder order) {
        ParkingSession s = order.getSession();
        return new OrderResponse(order.getMerchantOrderId(), order.getType(), order.getStatus(), order.getAmount(),
                order.getDurationMin(), order.getCreatedAt(), order.getPaidAt(),
                new Session(s.getId(), s.getStatus(), s.getStartTime(), s.getEndTime(), s.getZone().getName(),
                        s.getVehicle().getLicensePlate()));
    }
}
