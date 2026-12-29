package rs.ac.uns.sep.team15.psp.bank.service;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import rs.ac.uns.sep.team15.psp.bank.client.BankPaymentClient;
import rs.ac.uns.sep.team15.psp.bank.exception.BankUnavailableException;
import rs.ac.uns.sep.team15.psp.bank.repository.BankPaymentRepository;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;

@Component
@RequiredArgsConstructor
@Slf4j
public class BankStatusReconciliationJob {
    private static final int BATCH_SIZE = 25;

    private final BankPaymentRepository payments;
    private final BankPaymentClient bank;
    private final BankCallbackProcessor processor;
    private UUID cursor;

    @Scheduled(initialDelay = 1, fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    public void reconcile() {
        var batch = payments.findForStatusCheck(TransactionStatus.PENDING, cursor == null,
                cursor == null ? new UUID(0, 0) : cursor, PageRequest.ofSize(BATCH_SIZE));
        for (var payment : batch) {
            try {
                bank.getStatus(payment.getStan(), payment.getPspTimestamp()).ifPresentOrElse(
                        processor::reconcile, () -> processor.expireUnissuedForm(payment.getTransactionId()));
            } catch (BankUnavailableException e) {
                log.warn("Bank status unavailable for PSP transaction {}", payment.getTransactionId());
                cursor = batch.size() < BATCH_SIZE && payment.getId().equals(batch.getLast().getId()) ? null : payment.getId();
                return;
            } catch (RuntimeException e) {
                log.error("Bank reconciliation failed for PSP transaction {}", payment.getTransactionId(), e);
            }
        }
        // Rotate through pending rows even if earlier payments are still waiting.
        cursor = batch.size() == BATCH_SIZE ? batch.getLast().getId() : null;
    }
}
