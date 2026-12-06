package rs.ac.uns.sep.team15.parkingsystem.session.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.user.User;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.Vehicle;
import rs.ac.uns.sep.team15.parkingsystem.zone.ParkingZone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class ParkingOrderTests {

    private static final Instant CREATED_AT = Instant.parse("2027-01-18T16:30:00Z");
    private static final Instant NOW = Instant.parse("2027-01-18T16:31:00Z");

    private final User actor = mock(User.class);
    private final ParkingSession session = new ParkingSession(actor, mock(Vehicle.class), mock(ParkingZone.class),
            CREATED_AT);
    private final ParkingOrder order = new ParkingOrder(session, actor, OrderType.INITIAL, 60,
            new Money(new BigDecimal("100.00"), "RSD"), UUID.randomUUID(), UUID.randomUUID(), CREATED_AT);

    @Test
    void creationHistoryHasNoOldStatusAndTheCreationTime() {
        StatusHistory row = order.creationHistory("CHECKOUT", actor);

        assertThat(row.getEntityType()).isEqualTo(StatusHistory.ORDER);
        assertThat(row.getOldStatus()).isNull();
        assertThat(row.getNewStatus()).isEqualTo("CREATED");
        assertThat(row.getReason()).isEqualTo("CHECKOUT");
        assertThat(row.getActor()).isSameAs(actor);
        assertThat(row.getChangedAt()).isEqualTo(CREATED_AT);

        StatusHistory sessionRow = session.creationHistory("CHECKOUT", null);
        assertThat(sessionRow.getEntityType()).isEqualTo(StatusHistory.SESSION);
        assertThat(sessionRow.getOldStatus()).isNull();
        assertThat(sessionRow.getNewStatus()).isEqualTo("PENDING_PAYMENT");
        assertThat(sessionRow.getActor()).isNull();
    }

    @Test
    void acknowledgeSetsTransactionAndStatusTogetherAndReturnsTheRow() {
        StatusHistory row = order.acknowledge("psp-1", "PSP_INIT", actor, NOW);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(order.getPspTransactionId()).isEqualTo("psp-1");
        assertThat(order.getUpdatedAt()).isEqualTo(NOW);
        assertThat(row.getEntityType()).isEqualTo(StatusHistory.ORDER);
        assertThat(row.getOldStatus()).isEqualTo("CREATED");
        assertThat(row.getNewStatus()).isEqualTo("PENDING_PAYMENT");
        assertThat(row.getReason()).isEqualTo("PSP_INIT");
        assertThat(row.getActor()).isSameAs(actor);
        assertThat(row.getChangedAt()).isEqualTo(NOW);
    }

    @Test
    void secondAcknowledgeChangesNothing() {
        order.acknowledge("psp-1", "PSP_INIT", actor, NOW);

        assertThatThrownBy(() -> order.acknowledge("psp-2", "PSP_INIT", actor, NOW.plusSeconds(60)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(order.getPspTransactionId()).isEqualTo("psp-1");
        assertThat(order.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void markPaidRecordsThePaymentAndKeepsTheStoredTransaction() {
        order.acknowledge("psp-1", "PSP_INIT", actor, NOW);

        StatusHistory row = order.markPaid("psp-other", CREATED_AT.plusSeconds(30), "PSP_SUCCESS", NOW);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(order.getPspTransactionId()).isEqualTo("psp-1");
        assertThat(order.getPaidAt()).isEqualTo(CREATED_AT.plusSeconds(30));
        assertThat(row.getOldStatus()).isEqualTo("PENDING_PAYMENT");
        assertThat(row.getNewStatus()).isEqualTo("PAID");
        assertThat(row.getActor()).isNull();
        assertThat(row.getChangedAt()).isEqualTo(NOW);
    }

    @Test
    void markPaidFromCreatedStoresTheTransaction() {
        order.markPaid("psp-1", NOW, "PSP_SUCCESS", NOW);

        assertThat(order.getPspTransactionId()).isEqualTo("psp-1");
    }

    @Test
    void failStoresTheTransactionOnlyIfMissing() {
        StatusHistory row = order.fail("psp-1", "PSP_FAILED", NOW);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.FAILED);
        assertThat(order.getPspTransactionId()).isEqualTo("psp-1");
        assertThat(order.getPaidAt()).isNull();
        assertThat(row.getOldStatus()).isEqualTo("CREATED");
        assertThat(row.getNewStatus()).isEqualTo("FAILED");
    }

    @Test
    void requireRefundOnlyFromPaid() {
        assertThatThrownBy(() -> order.requireRefund("OVERLAP", NOW)).isInstanceOf(IllegalStateException.class);
        order.fail("psp-1", "PSP_FAILED", NOW);
        assertThatThrownBy(() -> order.requireRefund("OVERLAP", NOW)).isInstanceOf(IllegalStateException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.FAILED);
    }

    @Test
    void requireRefundAfterPaid() {
        order.markPaid("psp-1", NOW, "PSP_SUCCESS", NOW);

        StatusHistory row = order.requireRefund("OVERLAP", NOW);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUND_PENDING);
        assertThat(order.getPaidAt()).isEqualTo(NOW);
        assertThat(row.getOldStatus()).isEqualTo("PAID");
        assertThat(row.getReason()).isEqualTo("OVERLAP");
    }

    @Test
    void refundLatePaymentRecordsTheMoney() {
        order.fail("psp-1", "PSP_EXPIRED", NOW);

        StatusHistory row = order.refundLatePayment("psp-1", NOW, "PSP_SUCCESS", NOW.plusSeconds(60));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUND_PENDING);
        assertThat(order.getPaidAt()).isEqualTo(NOW);
        assertThat(row.getOldStatus()).isEqualTo("FAILED");
    }

    @Test
    void refundLatePaymentNeedsAClosedUnpaidOrder() {
        assertThatThrownBy(() -> order.refundLatePayment("psp-1", NOW, "PSP_SUCCESS", NOW))
                .isInstanceOf(IllegalStateException.class);
        order.markPaid("psp-1", NOW, "PSP_SUCCESS", NOW);
        assertThatThrownBy(() -> order.refundLatePayment("psp-1", NOW.plusSeconds(5), "PSP_SUCCESS", NOW))
                .isInstanceOf(IllegalStateException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(order.getPaidAt()).isEqualTo(NOW);
    }

    @Test
    void secondMarkPaidChangesNothing() {
        order.markPaid("psp-1", NOW, "PSP_SUCCESS", NOW);

        assertThatThrownBy(() -> order.markPaid("psp-1", NOW.plusSeconds(1), "PSP_SUCCESS", NOW))
                .isInstanceOf(IllegalStateException.class);

        assertThat(order.getPaidAt()).isEqualTo(NOW);
    }

    @Test
    void cancelAbandonedClosesACreatedOrder() {
        StatusHistory row = order.cancelAbandoned("ORDER_TTL", NOW);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getUpdatedAt()).isEqualTo(NOW);
        assertThat(row.getEntityType()).isEqualTo(StatusHistory.ORDER);
        assertThat(row.getOldStatus()).isEqualTo("CREATED");
        assertThat(row.getNewStatus()).isEqualTo("CANCELLED");
        assertThat(row.getReason()).isEqualTo("ORDER_TTL");
        assertThat(row.getActor()).isNull();
        assertThat(row.getChangedAt()).isEqualTo(NOW);
    }

    @Test
    void cancelAbandonedNeverTouchesAPendingOrder() {
        order.acknowledge("psp-1", "PSP_INIT", actor, NOW);

        assertThatThrownBy(() -> order.cancelAbandoned("ORDER_TTL", NOW.plusSeconds(60)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(order.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void cancelAbandonedNeverTouchesAClosedOrder() {
        ParkingOrder failed = newOrder();
        failed.fail("psp-1", "PSP_FAILED", NOW);
        order.markPaid("psp-2", NOW, "PSP_SUCCESS", NOW);

        assertThatThrownBy(() -> order.cancelAbandoned("ORDER_TTL", NOW)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> failed.cancelAbandoned("ORDER_TTL", NOW)).isInstanceOf(IllegalStateException.class);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(failed.getStatus()).isEqualTo(OrderStatus.FAILED);
    }

    private ParkingOrder newOrder() {
        return new ParkingOrder(session, actor, OrderType.INITIAL, 60, new Money(new BigDecimal("100.00"), "RSD"),
                UUID.randomUUID(), UUID.randomUUID(), CREATED_AT);
    }
}
