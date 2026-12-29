package rs.ac.uns.sep.team15.parkingsystem.session.model;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus.*;

class SessionStatusTests {

    private static final Map<SessionStatus, Set<SessionStatus>> ALLOWED = Map.of(
            PENDING_PAYMENT, EnumSet.of(ACTIVE, CANCELLED),
            ACTIVE, EnumSet.of(EXPIRED),
            EXPIRED, EnumSet.of(ACTIVE),
            CANCELLED, EnumSet.noneOf(SessionStatus.class));

    @Test
    void allowsExactlyTheAdrTransitions() {
        for (SessionStatus from : SessionStatus.values()) {
            for (SessionStatus to : SessionStatus.values()) {
                assertThat(from.canChangeTo(to)).as(from + " -> " + to).isEqualTo(ALLOWED.get(from).contains(to));
            }
        }
    }

    @Test
    void onlyCancelledIsTerminal() {
        assertThat(EXPIRED.next()).containsExactly(ACTIVE);
        assertThat(CANCELLED.next()).isEmpty();
    }
}
