package rs.ac.uns.sep.team15.parkingsystem.session.model;

import java.util.EnumSet;
import java.util.Set;

/** ADR 0010. A session never goes back to {@code ACTIVE}. */
public enum SessionStatus {
    PENDING_PAYMENT, ACTIVE, EXPIRED, CANCELLED;

    public Set<SessionStatus> next() {
        return switch (this) {
            case PENDING_PAYMENT -> EnumSet.of(ACTIVE, CANCELLED);
            case ACTIVE -> EnumSet.of(EXPIRED);
            case EXPIRED, CANCELLED -> EnumSet.noneOf(SessionStatus.class);
        };
    }

    public boolean canChangeTo(SessionStatus next) {
        return next().contains(next);
    }
}
