package rs.ac.uns.sep.team15.psp.transactions.service;

import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.StatusChangeSource;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatusHistory;
import rs.ac.uns.sep.team15.psp.transactions.repository.TransactionStatusHistoryRepository;
import rs.ac.uns.sep.team15.psp.webhook.service.MerchantWebhookOutbox;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentOutcomeService {

    private final TransactionStatusHistoryRepository historyRepository;
    private final MerchantWebhookOutbox webhookOutbox;

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean confirmSuccess(PspTransaction transaction, String globalTransactionId, Instant occurredAt,
                                  Instant now, StatusChangeSource source) {
        TransactionStatus previous = transaction.getStatus();
        switch (previous) {
            case PENDING -> transaction.changeStatus(TransactionStatus.SUCCESS, now);
            case FAILED, ERROR, EXPIRED -> {
                log.warn("Payment provider confirmed funds after {} for transaction {}", previous, transaction.getId());
                transaction.confirmLatePayment(now);
            }
            default -> {
                return false;
            }
        }

        recordChange(transaction, previous, now, source);
        webhookOutbox.enqueue(transaction, globalTransactionId, occurredAt);
        return true;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean settle(PspTransaction transaction, TransactionStatus finalStatus,
                          Instant now, StatusChangeSource source) {
        if (finalStatus != TransactionStatus.FAILED && finalStatus != TransactionStatus.ERROR
                && finalStatus != TransactionStatus.EXPIRED) {
            throw new IllegalArgumentException("Settlement status must be FAILED, ERROR, or EXPIRED");
        }
        if (transaction.getStatus() != TransactionStatus.PENDING) {
            return false;
        }

        TransactionStatus previous = transaction.getStatus();
        transaction.changeStatus(finalStatus, now);
        recordChange(transaction, previous, now, source);
        webhookOutbox.enqueue(transaction, null, now);
        return true;
    }

    private void recordChange(PspTransaction transaction, TransactionStatus previous,
                              Instant now, StatusChangeSource source) {
        historyRepository.save(new TransactionStatusHistory(
                transaction.getId(), previous, transaction.getStatus(), source, now));
    }
}
