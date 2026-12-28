package rs.ac.uns.sep.team15.psp.transactions.job;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.bank.client.BankPaymentClient;
import rs.ac.uns.sep.team15.psp.bank.exception.BankRejectedException;
import rs.ac.uns.sep.team15.psp.bank.exception.BankUnavailableException;
import rs.ac.uns.sep.team15.psp.transactions.service.MerchantRefundService;
import rs.ac.uns.sep.team15.psp.transactions.service.RefundJob;

@Component
@RequiredArgsConstructor
@Slf4j
public class MerchantRefundWorker {

    private final MerchantRefundService refunds;
    private final BankPaymentClient bank;

    @Scheduled(fixedDelayString = "${psp.refund.poll-interval-ms:2000}")
    void processRefunds() {
        refunds.claimBatch().forEach(this::reverse);
    }

    private void reverse(RefundJob job) {
        try {
            bank.reversePayment(job.globalTransactionId(), job.amount(), job.currency());
            refunds.confirmReversal(job.transactionId(), job.globalTransactionId());
        } catch (BankUnavailableException e) {
            refunds.retry(job.refundRequestId(), "Bank reversal outcome is unknown");
            log.warn("Bank did not confirm refund for transaction {}; it will be retried", job.transactionId());
        } catch (BankRejectedException e) {
            refunds.fail(job.refundRequestId(), "Bank rejected reversal");
        } catch (RuntimeException e) {
            refunds.retry(job.refundRequestId(), "Unexpected bank client failure");
            log.error("Unexpected failure requesting bank reversal for transaction {}", job.transactionId());
        }
    }
}