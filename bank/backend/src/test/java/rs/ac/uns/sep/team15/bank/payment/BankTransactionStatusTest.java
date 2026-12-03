package rs.ac.uns.sep.team15.bank.payment;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;

class BankTransactionStatusTest {

    @Test
    void createdCanReserveFailOrExpire() {
        assertTrue(BankTransactionStatus.CREATED.canTransitionTo(BankTransactionStatus.RESERVED));
        assertTrue(BankTransactionStatus.CREATED.canTransitionTo(BankTransactionStatus.FAILED));
        assertTrue(BankTransactionStatus.CREATED.canTransitionTo(BankTransactionStatus.EXPIRED));
        assertFalse(BankTransactionStatus.CREATED.canTransitionTo(BankTransactionStatus.REVERSED));
    }

    @Test
    void onlyReservedCanBeReversed() {
        assertTrue(BankTransactionStatus.RESERVED.canTransitionTo(BankTransactionStatus.REVERSED));
        assertFalse(BankTransactionStatus.RESERVED.canTransitionTo(BankTransactionStatus.FAILED));
    }

    @Test
    void terminalStatesCannotChange() {
        for (BankTransactionStatus terminal : new BankTransactionStatus[]{
                BankTransactionStatus.FAILED, BankTransactionStatus.EXPIRED, BankTransactionStatus.REVERSED}) {
            assertTrue(terminal.isTerminal());
            for (BankTransactionStatus next : BankTransactionStatus.values()) {
                assertFalse(terminal.canTransitionTo(next));
            }
        }
    }

    @Test
    void entityRejectsIllegalTransition() {
        BankTransaction tx = new BankTransaction();
        tx.changeStatus(BankTransactionStatus.FAILED);
        assertThrows(ConflictException.class, () -> tx.changeStatus(BankTransactionStatus.RESERVED));
    }
}