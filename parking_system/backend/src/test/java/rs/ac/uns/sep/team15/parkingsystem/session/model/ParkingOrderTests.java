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
}
