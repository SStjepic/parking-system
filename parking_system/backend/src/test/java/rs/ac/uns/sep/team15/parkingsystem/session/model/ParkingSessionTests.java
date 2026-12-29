package rs.ac.uns.sep.team15.parkingsystem.session.model;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.parkingsystem.user.User;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.Vehicle;
import rs.ac.uns.sep.team15.parkingsystem.zone.ParkingZone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class ParkingSessionTests {

    private static final Instant CREATED_AT = Instant.parse("2027-01-18T16:30:00Z");
    private static final Instant NOW = Instant.parse("2027-01-18T16:31:00Z");

    private final ParkingSession session = new ParkingSession(mock(User.class), mock(Vehicle.class),
            mock(ParkingZone.class), CREATED_AT);

    @Test
    void activateSetsTimesAndStatusTogether() {
        StatusHistory row = session.activate(CREATED_AT.plusSeconds(10), 120, "PSP_SUCCESS", NOW);

        assertThat(session.getStatus()).isEqualTo(SessionStatus.ACTIVE);
        assertThat(session.getStartTime()).isEqualTo(CREATED_AT.plusSeconds(10));
        assertThat(session.getEndTime()).isEqualTo(CREATED_AT.plusSeconds(10 + 7200));
        assertThat(row.getEntityType()).isEqualTo(StatusHistory.SESSION);
        assertThat(row.getOldStatus()).isEqualTo("PENDING_PAYMENT");
        assertThat(row.getNewStatus()).isEqualTo("ACTIVE");
        assertThat(row.getActor()).isNull();
        assertThat(row.getChangedAt()).isEqualTo(NOW);
    }

    @Test
    void expireOnlyFromActive() {
        assertThatThrownBy(() -> session.expire("PAID_TIME_ENDED", NOW)).isInstanceOf(IllegalStateException.class);
        session.activate(CREATED_AT, 60, "PSP_SUCCESS", NOW);

        StatusHistory row = session.expire("PAID_TIME_ENDED", NOW);

        assertThat(session.getStatus()).isEqualTo(SessionStatus.EXPIRED);
        assertThat(session.getEndTime()).isEqualTo(CREATED_AT.plusSeconds(3600));
        assertThat(row.getOldStatus()).isEqualTo("ACTIVE");
        assertThat(row.getNewStatus()).isEqualTo("EXPIRED");
    }

    @Test
    void cancelOnlyWhilePending() {
        StatusHistory row = session.cancel("ORDER_FAILED", NOW);

        assertThat(session.getStatus()).isEqualTo(SessionStatus.CANCELLED);
        assertThat(row.getNewStatus()).isEqualTo("CANCELLED");
        assertThatThrownBy(() -> session.activate(NOW, 60, "PSP_SUCCESS", NOW))
                .isInstanceOf(IllegalStateException.class);
        assertThat(session.getStartTime()).isNull();
        assertThat(session.getStatus()).isEqualTo(SessionStatus.CANCELLED);
    }

    @Test
    void activeSessionCannotBeCancelledOrActivatedAgain() {
        session.activate(CREATED_AT, 60, "PSP_SUCCESS", NOW);

        assertThatThrownBy(() -> session.cancel("X", NOW)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> session.activate(NOW, 120, "X", NOW)).isInstanceOf(IllegalStateException.class);
        assertThat(session.getEndTime()).isEqualTo(CREATED_AT.plusSeconds(3600));
    }

    @Test
    void extensionAddsPaidTimeToAnActiveSessionWithoutChangingItsStatus() {
        session.activate(CREATED_AT, 60, "PSP_SUCCESS", NOW);

        Optional<StatusHistory> history = session.extend(CREATED_AT.plusSeconds(3599), 120, "EXTENSION_ORDER", NOW);

        assertThat(session.getStatus()).isEqualTo(SessionStatus.ACTIVE);
        assertThat(session.getEndTime()).isEqualTo(CREATED_AT.plusSeconds(10800));
        assertThat(history).isEmpty();
    }

    @Test
    void extensionReopensExpiredSessionOnlyWhenPaidBeforeItsEnd() {
        session.activate(CREATED_AT, 60, "PSP_SUCCESS", NOW);
        Instant oldEnd = CREATED_AT.plusSeconds(3600);
        session.expire("SESSION_ENDED", oldEnd);
        Instant reopenedAt = oldEnd.plusSeconds(30);

        StatusHistory history = session.extend(oldEnd.minusMillis(1), 120, "EXTENSION_ORDER", reopenedAt).orElseThrow();

        assertThat(session.getStatus()).isEqualTo(SessionStatus.ACTIVE);
        assertThat(session.getEndTime()).isEqualTo(oldEnd.plusSeconds(7200));
        assertThat(history.getOldStatus()).isEqualTo("EXPIRED");
        assertThat(history.getNewStatus()).isEqualTo("ACTIVE");
        assertThat(history.getReason()).isEqualTo("EXTENSION_ORDER");
        assertThat(history.getChangedAt()).isEqualTo(reopenedAt);
    }

    @Test
    void extensionRejectsInvalidStateDurationAndPaymentTimeWithoutMutation() {
        assertThatThrownBy(() -> session.extend(CREATED_AT, 60, "EXTENSION_ORDER", NOW))
                .isInstanceOf(IllegalStateException.class);
        session.activate(CREATED_AT, 60, "PSP_SUCCESS", NOW);
        Instant oldEnd = CREATED_AT.plusSeconds(3600);

        assertThatThrownBy(() -> session.extend(oldEnd, 60, "EXTENSION_ORDER", NOW))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> session.extend(oldEnd.minusSeconds(1), 0, "EXTENSION_ORDER", NOW))
                .isInstanceOf(IllegalStateException.class);
        assertThat(session.getStatus()).isEqualTo(SessionStatus.ACTIVE);
        assertThat(session.getEndTime()).isEqualTo(oldEnd);
    }

    @Test
    void displayStatusFollowsEndTime() {
        session.activate(CREATED_AT, 60, "PSP_SUCCESS", NOW);
        Instant end = CREATED_AT.plusSeconds(3600);

        assertThat(session.displayStatus(end.minusMillis(1))).isEqualTo(SessionStatus.ACTIVE);
        assertThat(session.displayStatus(end)).isEqualTo(SessionStatus.EXPIRED);
        assertThat(session.displayStatus(end.plusSeconds(60))).isEqualTo(SessionStatus.EXPIRED);
        assertThat(session.getStatus()).isEqualTo(SessionStatus.ACTIVE);
    }

    @Test
    void displayStatusOfOtherStatusesIsTheStoredOne() {
        assertThat(session.displayStatus(NOW)).isEqualTo(SessionStatus.PENDING_PAYMENT);
        session.cancel("ORDER_FAILED", NOW);
        assertThat(session.displayStatus(NOW)).isEqualTo(SessionStatus.CANCELLED);

        ParkingSession expired = new ParkingSession(mock(User.class), mock(Vehicle.class), mock(ParkingZone.class),
                CREATED_AT);
        expired.activate(CREATED_AT, 60, "PSP_SUCCESS", NOW);
        expired.expire("SESSION_ENDED", CREATED_AT.plusSeconds(3600));
        assertThat(expired.displayStatus(CREATED_AT)).isEqualTo(SessionStatus.EXPIRED);
    }
}
