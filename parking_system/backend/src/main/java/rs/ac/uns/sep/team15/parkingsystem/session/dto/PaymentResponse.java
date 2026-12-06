package rs.ac.uns.sep.team15.parkingsystem.session.dto;

import java.time.Instant;
import java.util.UUID;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderType;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingOrder;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;

/** One order in the payment history and in a session's detail. */
public record PaymentResponse(
        UUID merchantOrderId,
        OrderType type,
        OrderStatus status,
        Money amount,
        int durationMin,
        Instant createdAt,
        Instant paidAt,
        String pspTransactionId,
        UUID sessionId,
        String zoneName,
        String licensePlate
) {

    public static PaymentResponse of(ParkingOrder order) {
        ParkingSession session = order.getSession();
        return new PaymentResponse(order.getMerchantOrderId(), order.getType(), order.getStatus(), order.getAmount(),
                order.getDurationMin(), order.getCreatedAt(), order.getPaidAt(), order.getPspTransactionId(),
                session.getId(), session.getZone().getName(), session.getVehicle().getLicensePlate());
    }
}
