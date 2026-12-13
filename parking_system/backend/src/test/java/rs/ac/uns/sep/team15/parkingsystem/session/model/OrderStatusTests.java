package rs.ac.uns.sep.team15.parkingsystem.session.model;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus.*;

class OrderStatusTests {

    // ADR 0010, written out independently of the enum.
    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = Map.of(
            CREATED, EnumSet.of(PENDING_PAYMENT, PAID, FAILED, CANCELLED),
            PENDING_PAYMENT, EnumSet.of(PAID, FAILED),
            PAID, EnumSet.of(REFUND_PENDING),
            FAILED, EnumSet.of(REFUND_PENDING),
            CANCELLED, EnumSet.of(REFUND_PENDING),
            REFUND_PENDING, EnumSet.of(REFUNDED),
            REFUNDED, EnumSet.noneOf(OrderStatus.class));

    @Test
    void allowsExactlyTheAdrTransitions() {
        for (OrderStatus from : OrderStatus.values()) {
            for (OrderStatus to : OrderStatus.values()) {
                assertThat(from.canChangeTo(to)).as(from + " -> " + to).isEqualTo(ALLOWED.get(from).contains(to));
            }
        }
    }

    @Test
    void refundedIsTerminalAndNoStatusLoopsToItself() {
        assertThat(REFUNDED.next()).isEmpty();
        for (OrderStatus status : OrderStatus.values()) {
            assertThat(status.canChangeTo(status)).isFalse();
        }
    }

    @Test
    void paymentNeverMovesBackToOpen() {
        for (OrderStatus status : EnumSet.of(PAID, FAILED, CANCELLED, REFUND_PENDING, REFUNDED)) {
            assertThat(status.isClosed()).isTrue();
            assertThat(status.canChangeTo(CREATED) || status.canChangeTo(PENDING_PAYMENT) || status.canChangeTo(PAID))
                    .as(status.name()).isFalse();
        }
        assertThat(CREATED.isClosed()).isFalse();
        assertThat(PENDING_PAYMENT.isClosed()).isFalse();
    }
}
