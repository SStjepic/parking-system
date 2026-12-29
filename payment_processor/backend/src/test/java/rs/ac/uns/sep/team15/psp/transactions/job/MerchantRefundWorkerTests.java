package rs.ac.uns.sep.team15.psp.transactions.job;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.psp.bank.client.BankPaymentClient;
import rs.ac.uns.sep.team15.psp.bank.exception.BankRejectedException;
import rs.ac.uns.sep.team15.psp.bank.exception.BankUnavailableException;
import rs.ac.uns.sep.team15.psp.transactions.service.MerchantRefundService;
import rs.ac.uns.sep.team15.psp.transactions.service.RefundJob;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MerchantRefundWorkerTests {

    private static final UUID REQUEST_ID = UUID.randomUUID();
    private static final UUID TRANSACTION_ID = UUID.randomUUID();
    private static final String GLOBAL_TRANSACTION_ID = "GTX-123";
    private static final RefundJob JOB = new RefundJob(REQUEST_ID, TRANSACTION_ID, GLOBAL_TRANSACTION_ID,
            new BigDecimal("70.00"), "RSD");

    @Test
    void recordsReversalOnlyAfterBankConfirmsSuccess() {
        MerchantRefundService refunds = mock(MerchantRefundService.class);
        BankPaymentClient bank = mock(BankPaymentClient.class);
        when(refunds.claimBatch()).thenReturn(List.of(JOB));

        new MerchantRefundWorker(refunds, bank).processRefunds();

        verify(bank).reversePayment(GLOBAL_TRANSACTION_ID, JOB.amount(), JOB.currency());
        verify(refunds).confirmReversal(TRANSACTION_ID, GLOBAL_TRANSACTION_ID);
        verify(refunds, never()).retry(REQUEST_ID, "Bank reversal outcome is unknown");
        verify(refunds, never()).fail(REQUEST_ID, "Bank rejected reversal");
    }

    @Test
    void retriesAnUnknownBankOutcomeAndStopsOnDefinitiveRejection() {
        MerchantRefundService refunds = mock(MerchantRefundService.class);
        BankPaymentClient bank = mock(BankPaymentClient.class);
        when(refunds.claimBatch()).thenReturn(List.of(JOB));
        doThrow(new BankUnavailableException("unknown")).when(bank)
                .reversePayment(GLOBAL_TRANSACTION_ID, JOB.amount(), JOB.currency());

        new MerchantRefundWorker(refunds, bank).processRefunds();

        verify(refunds).retry(REQUEST_ID, "Bank reversal outcome is unknown");
        verify(refunds, never()).confirmReversal(TRANSACTION_ID, GLOBAL_TRANSACTION_ID);

        when(refunds.claimBatch()).thenReturn(List.of(JOB));
        doThrow(new BankRejectedException("rejected")).when(bank)
                .reversePayment(GLOBAL_TRANSACTION_ID, JOB.amount(), JOB.currency());
        new MerchantRefundWorker(refunds, bank).processRefunds();

        verify(refunds).fail(REQUEST_ID, "Bank rejected reversal");
        verify(refunds).retry(REQUEST_ID, "Bank reversal outcome is unknown");
    }
}