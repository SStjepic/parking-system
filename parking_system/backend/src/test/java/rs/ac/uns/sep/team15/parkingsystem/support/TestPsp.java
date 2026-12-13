package rs.ac.uns.sep.team15.parkingsystem.support;

import java.util.UUID;

import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspTransaction;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspTransactionStatus;

public final class TestPsp {

    private TestPsp() {
    }

    /** Same transaction for the same order, like the real PSP's idempotent init. */
    public static PspTransaction created(UUID merchantOrderId) {
        return new PspTransaction("psp-" + merchantOrderId, PspTransactionStatus.CREATED,
                "http://localhost:5173/pay/" + merchantOrderId);
    }
}
