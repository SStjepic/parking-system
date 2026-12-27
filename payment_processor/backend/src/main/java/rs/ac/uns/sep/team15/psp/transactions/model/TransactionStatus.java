package rs.ac.uns.sep.team15.psp.transactions.model;

import java.util.EnumSet;
import java.util.Set;

public enum TransactionStatus {
    CREATED, PENDING, SUCCESS, FAILED, ERROR, EXPIRED;

    private static final Set<TransactionStatus> FINAL_STATUSES = EnumSet.of(SUCCESS, FAILED, ERROR, EXPIRED);

    public boolean isFinal() {
        return FINAL_STATUSES.contains(this);
    }

    /** CREATED -> PENDING | final, PENDING -> final. Final statuses never change here. */
    public boolean canTransitionTo(TransactionStatus next) {
        return switch (this) {
            case CREATED -> next != CREATED;
            case PENDING -> next.isFinal();
            default -> false;
        };
    }
}