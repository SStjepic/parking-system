package rs.ac.uns.sep.team15.psp.bank.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.bank.dto.BankCallbackPayload;
import rs.ac.uns.sep.team15.psp.bank.exception.BankCallbackException;
import rs.ac.uns.sep.team15.psp.bank.model.BankCallbackEvent;
import rs.ac.uns.sep.team15.psp.bank.model.BankPayment;
import rs.ac.uns.sep.team15.psp.bank.model.CallbackOutcome;
import rs.ac.uns.sep.team15.psp.bank.repository.BankCallbackEventRepository;
import rs.ac.uns.sep.team15.psp.bank.repository.BankPaymentRepository;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.StatusChangeSource;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatusHistory;
import rs.ac.uns.sep.team15.psp.transactions.repository.PspTransactionRepository;
import rs.ac.uns.sep.team15.psp.transactions.repository.TransactionStatusHistoryRepository;

/** Applies one authenticated bank event to the PSP transaction, exactly once. */
@Service
@RequiredArgsConstructor
@Slf4j
public class BankCallbackProcessor {

    private final BankPaymentRepository bankPaymentRepository;
    private final BankCallbackEventRepository eventRepository;
    private final PspTransactionRepository transactionRepository;
    private final TransactionStatusHistoryRepository historyRepository;
    private final ParkingWebhookOutbox webhookOutbox;
    private final Clock clock;

    @Transactional
    public void process(BankCallbackPayload event) {
        BankPayment payment = bankPaymentRepository.findByStan(event.stan())
                .orElseThrow(() -> new BankCallbackException(HttpStatus.NOT_FOUND, "Unknown transaction"));

        // Lock first: parallel deliveries of the same event are processed one after the other.
        PspTransaction tx = transactionRepository.findByIdForUpdate(payment.getTransactionId())
                .orElseThrow(() -> new IllegalStateException("Transaction missing for stan " + event.stan()));

        if (eventRepository.existsById(event.eventId())) {
            log.debug("Duplicate bank event {} ignored", event.eventId());
            return;
        }

        Instant now = clock.instant();
        CallbackOutcome outcome = matchesStoredData(event, tx, payment)
                ? applyEvent(event, tx, payment, now)
                : CallbackOutcome.MISMATCH;

        if (outcome == CallbackOutcome.MISMATCH) {
            // Acknowledged so the bank stops retrying, but nothing is applied. A human must look at it.
            log.error("ALERT: bank event {} ({}) does not match transaction {}", event.eventId(),
                    event.status(), tx.getId());
        }
        eventRepository.save(new BankCallbackEvent(event.eventId(), tx.getId(), outcome, now));
    }

    private boolean matchesStoredData(BankCallbackPayload event, PspTransaction tx, BankPayment payment) {
        return payment.getPspTimestamp().equals(event.pspTimestamp())
                && tx.hasSameAmountAs(event.amount(), event.currency());
    }

    private CallbackOutcome applyEvent(BankCallbackPayload event, PspTransaction tx,
                                       BankPayment payment, Instant now) {
        payment.applyCallback(event.status(), event.globalTransactionId(),
                event.acquirerTimestamp(), event.failureReason(), now);

        return switch (event.status()) {
            case RESERVED -> applyReservation(tx,event, now);
            case FAILED -> settle(tx, TransactionStatus.FAILED, now);
            case EXPIRED -> settle(tx, TransactionStatus.EXPIRED, now);
            case CREATED, REVERSED -> CallbackOutcome.IGNORED;   // a reversal belongs to the refund flow
        };
    }

    private CallbackOutcome applyReservation(PspTransaction tx, BankCallbackPayload event, Instant now) {
        TransactionStatus previous = tx.getStatus();
        switch (previous) {
            case PENDING -> tx.changeStatus(TransactionStatus.SUCCESS, now);
            case FAILED, ERROR, EXPIRED -> {
                // Money arrived after the PSP had already reported a failure. It is never hidden:
                // the transaction becomes SUCCESS and the merchant is told (a new event), so it can refund.
                log.warn("Funds reserved after {} for transaction {}", previous, tx.getId());
                tx.confirmLatePayment(now);
            }
            default -> {
                return CallbackOutcome.IGNORED;   // already SUCCESS
            }
        }
        recordChange(tx, previous, now);
        Instant occurredAt = event.acquirerTimestamp() != null ? event.acquirerTimestamp() : now;
        webhookOutbox.enqueue(tx, event.globalTransactionId(), occurredAt);
        return CallbackOutcome.APPLIED;
    }

    private CallbackOutcome settle(PspTransaction tx, TransactionStatus target, Instant now) {
        if (tx.getStatus() != TransactionStatus.PENDING) {
            return CallbackOutcome.IGNORED;
        }
        TransactionStatus previous = tx.getStatus();
        tx.changeStatus(target, now);
        recordChange(tx, previous, now);
        webhookOutbox.enqueue(tx, null, now);
        return CallbackOutcome.APPLIED;
    }

    private void recordChange(PspTransaction tx, TransactionStatus previous, Instant now) {
        historyRepository.save(new TransactionStatusHistory(
                tx.getId(), previous, tx.getStatus(), StatusChangeSource.BANK_CALLBACK, now));
    }
}