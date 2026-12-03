package rs.ac.uns.sep.team15.bank.payment.model;

public enum BankTransactionStatus {
    CREATED, RESERVED, FAILED, EXPIRED, REVERSED;

    public boolean canTransitionTo(BankTransactionStatus next) {
        return switch (this) {
            case CREATED -> next == RESERVED || next == FAILED || next == EXPIRED;
            case RESERVED -> next == REVERSED;
            case FAILED, EXPIRED, REVERSED -> false;
        };
    }

    public boolean isTerminal() {
        return this != CREATED && this != RESERVED;
    }
}
