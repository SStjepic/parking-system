package rs.ac.uns.sep.team15.parkingsystem.session.model;

import java.util.EnumSet;
import java.util.Set;

/** ADR 0010. {@code FAILED} and {@code CANCELLED} aren't final: money received later must be refunded. */
public enum OrderStatus {
    CREATED, PENDING_PAYMENT, PAID, FAILED, CANCELLED, REFUND_PENDING, REFUNDED;

    public Set<OrderStatus> next() {
        return switch (this) {
            case CREATED -> EnumSet.of(PENDING_PAYMENT, PAID, FAILED, CANCELLED);
            case PENDING_PAYMENT -> EnumSet.of(PAID, FAILED);
            case PAID, FAILED, CANCELLED -> EnumSet.of(REFUND_PENDING);
            case REFUND_PENDING -> EnumSet.of(REFUNDED);
            case REFUNDED -> EnumSet.noneOf(OrderStatus.class);
        };
    }

    public boolean canChangeTo(OrderStatus next) {
        return next().contains(next);
    }

    /** No PSP call can change the outcome anymore. */
    public boolean isClosed() {
        return this != CREATED && this != PENDING_PAYMENT;
    }
}
