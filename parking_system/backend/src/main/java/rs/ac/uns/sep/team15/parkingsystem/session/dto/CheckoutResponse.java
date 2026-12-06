package rs.ac.uns.sep.team15.parkingsystem.session.dto;

import java.util.UUID;

import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;


/** {@code paymentUrl} is set only while the order waits for payment; otherwise {@code orderStatus} says why. */
public record CheckoutResponse(
        UUID sessionId,
        UUID merchantOrderId,
        OrderStatus orderStatus,
        String paymentUrl
) { }
