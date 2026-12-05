package rs.ac.uns.sep.team15.parkingsystem.payment.client;

/** The PSP's transaction statuses (contract: docs/api/parking-psp.md, Statuses). */
public enum PspTransactionStatus {
    CREATED, PENDING, SUCCESS, FAILED, ERROR, EXPIRED;

    public boolean isFinal() {
        return this != CREATED && this != PENDING;
    }
}
