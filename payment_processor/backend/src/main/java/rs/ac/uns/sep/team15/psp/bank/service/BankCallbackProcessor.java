package rs.ac.uns.sep.team15.psp.bank.service;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.bank.dto.BankCallbackPayload;
import rs.ac.uns.sep.team15.psp.bank.dto.BankStatusSnapshot;
import rs.ac.uns.sep.team15.psp.bank.model.BankPaymentStatus;
import rs.ac.uns.sep.team15.psp.bank.exception.BankCallbackException;
import rs.ac.uns.sep.team15.psp.bank.model.BankCallbackEvent;
import rs.ac.uns.sep.team15.psp.bank.model.BankPayment;
import rs.ac.uns.sep.team15.psp.bank.model.BankPaymentStatus;
import rs.ac.uns.sep.team15.psp.bank.model.CallbackOutcome;
import rs.ac.uns.sep.team15.psp.bank.repository.BankCallbackEventRepository;
import rs.ac.uns.sep.team15.psp.bank.repository.BankPaymentRepository;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.StatusChangeSource;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatusHistory;
import rs.ac.uns.sep.team15.psp.transactions.repository.PspTransactionRepository;
import rs.ac.uns.sep.team15.psp.transactions.repository.TransactionStatusHistoryRepository;
import rs.ac.uns.sep.team15.psp.transactions.service.MerchantRefundService;

/** Applies one authenticated bank event to the PSP transaction, exactly once. */
@Service
@RequiredArgsConstructor
@Slf4j
public class BankCallbackProcessor {

    private final BankPaymentRepository bankPaymentRepository;
    private final BankCallbackEventRepository eventRepository;
    private final PspTransactionRepository transactionRepository;
    private final TransactionStatusHistoryRepository historyRepository;
    private final MerchantWebhookOutbox webhookOutbox;
    private final MerchantRefundService refunds;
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
                ? applyEvent(event, tx, payment, now, StatusChangeSource.BANK_CALLBACK)
                : CallbackOutcome.MISMATCH;

        if (outcome == CallbackOutcome.MISMATCH) {
            // Acknowledged so the bank stops retrying, but nothing is applied. A human must look at it.
            log.error("ALERT: bank event {} ({}) does not match transaction {}", event.eventId(),
                    event.status(), tx.getId());
        }
        eventRepository.save(new BankCallbackEvent(event.eventId(), tx.getId(), outcome, now));
    }

    @Transactional
    public void reconcile(BankStatusSnapshot snapshot) {
        BankPaymentStatus status = snapshot.persistedStatus();
        if (status != BankPaymentStatus.RESERVED && status != BankPaymentStatus.FAILED
                && status != BankPaymentStatus.EXPIRED) return;
        if (status == BankPaymentStatus.RESERVED && (snapshot.globalTransactionId() == null
                || snapshot.globalTransactionId().isBlank() || snapshot.acquirerTimestamp() == null)) {
            throw new IllegalArgumentException("Incomplete bank reservation status");
        }

        BankPayment existing = bankPaymentRepository.findByStan(snapshot.stan()).orElseThrow();
        PspTransaction tx = transactionRepository.findByIdForUpdate(existing.getTransactionId()).orElseThrow();
        if (tx.getStatus() != TransactionStatus.PENDING) return;
        BankPayment payment = bankPaymentRepository.findByTransactionId(tx.getId()).orElseThrow();
        BankCallbackPayload observation = new BankCallbackPayload(null, snapshot.merchantId(), snapshot.stan(),
                snapshot.pspTimestamp(), status, snapshot.globalTransactionId(), snapshot.acquirerTimestamp(),
                snapshot.amount(), snapshot.currency(), snapshot.amountRsd(), snapshot.failureReason());
        if (!matchesStoredData(observation, tx, payment)) {
            log.error("ALERT: bank status does not match transaction {}", tx.getId());
            return;
        }
        applyEvent(observation, tx, payment, clock.instant(), StatusChangeSource.BANK_STATUS_QUERY);
    }

    @Transactional
    public void expireUnissuedForm(UUID transactionId) {
        var tx = transactionRepository.findByIdForUpdate(transactionId).orElseThrow();
        Instant now = clock.instant();
        if (tx.getStatus() != TransactionStatus.PENDING || tx.getExpiresAt().isAfter(now)) return;
        var payment = bankPaymentRepository.findByTransactionId(transactionId).orElseThrow();
        // A successful initializer commits the form before handing its URL to the buyer.
        if (!payment.hasPaymentForm()) {
            settle(tx, TransactionStatus.EXPIRED, now, StatusChangeSource.BANK_STATUS_QUERY);
        }
    }

    private boolean matchesStoredData(BankCallbackPayload event, PspTransaction tx, BankPayment payment) {
        return payment.getPspTimestamp().equals(event.pspTimestamp())
                && tx.hasSameAmountAs(event.amount(), event.currency())
                && (event.status() != BankPaymentStatus.REVERSED
                    || java.util.Objects.equals(event.globalTransactionId(), payment.getGlobalTransactionId()));
    }

    private CallbackOutcome applyEvent(BankCallbackPayload event, PspTransaction tx,
                                       BankPayment payment, Instant now, StatusChangeSource source) {
        if ((tx.getStatus() == TransactionStatus.SUCCESS && event.status() != BankPaymentStatus.REVERSED)
                || (payment.getBankStatus() == BankPaymentStatus.REVERSED
                    && event.status() != BankPaymentStatus.REVERSED)) {
            return CallbackOutcome.IGNORED;
        }
        payment.applyCallback(event.status(), event.globalTransactionId(),
                event.acquirerTimestamp(), event.failureReason(), now);

        return switch (event.status()) {
            case RESERVED -> applyReservation(tx, event, now, source);
            case FAILED -> settle(tx, TransactionStatus.FAILED, now, source);
            case EXPIRED -> settle(tx, TransactionStatus.EXPIRED, now, source);
            case REVERSED -> {
                boolean matchedRefund = refunds.bankReversed(tx, payment.getGlobalTransactionId());
                if (!matchedRefund) {
                    log.warn("Bank reversal callback for transaction {} has no refund request", tx.getId());
                }
                yield matchedRefund ? CallbackOutcome.APPLIED : CallbackOutcome.IGNORED;
            }
            case CREATED -> CallbackOutcome.IGNORED;
        };
    }

    private CallbackOutcome applyReservation(PspTransaction tx, BankCallbackPayload event, Instant now, StatusChangeSource source) {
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
        recordChange(tx, previous, now, source);
        Instant occurredAt = event.acquirerTimestamp() != null ? event.acquirerTimestamp() : now;
        webhookOutbox.enqueue(tx, event.globalTransactionId(), occurredAt);
        return CallbackOutcome.APPLIED;
    }

    private CallbackOutcome settle(PspTransaction tx, TransactionStatus target, Instant now, StatusChangeSource source) {
        if (tx.getStatus() != TransactionStatus.PENDING) {
            return CallbackOutcome.IGNORED;
        }
        TransactionStatus previous = tx.getStatus();
        tx.changeStatus(target, now);
        recordChange(tx, previous, now, source);
        webhookOutbox.enqueue(tx, null, now);
        return CallbackOutcome.APPLIED;
    }

    private void recordChange(PspTransaction tx, TransactionStatus previous, Instant now, StatusChangeSource source) {
        historyRepository.save(new TransactionStatusHistory(
                tx.getId(), previous, tx.getStatus(), source, now));
    }
}