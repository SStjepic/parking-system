package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.time.Instant;
import java.util.UUID;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingOrder;

/** What the PSP call needs from a saved order, so no entity is used outside its transaction. */
record OrderSnapshot(UUID orderId, UUID sessionId, UUID merchantOrderId, Money amount, Instant createdAt,
                     OrderStatus status) {

    static OrderSnapshot of(ParkingOrder order) {
        return new OrderSnapshot(order.getId(), order.getSession().getId(), order.getMerchantOrderId(),
                order.getAmount(), order.getCreatedAt(), order.getStatus());
    }
}
