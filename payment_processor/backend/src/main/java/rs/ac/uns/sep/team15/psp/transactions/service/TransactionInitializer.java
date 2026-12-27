package rs.ac.uns.sep.team15.psp.transactions.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.transactions.exception.TransactionException;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.StatusChangeSource;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatusHistory;
import rs.ac.uns.sep.team15.psp.transactions.repository.PspTransactionRepository;
import rs.ac.uns.sep.team15.psp.transactions.repository.TransactionStatusHistoryRepository;

/**
 * One short database transaction that either finds the existing transaction for an order
 * or creates it. Kept in its own bean so the caller can retry after a unique-key conflict
 * in a fresh transaction (a failed PostgreSQL transaction cannot be reused).
 */
@Service
@RequiredArgsConstructor
class TransactionInitializer {

    // The contract allows at most 30 minutes to choose a payment method.
    private static final Duration MAX_PAYMENT_WINDOW = Duration.ofMinutes(30);

    private final PspTransactionRepository transactionRepository;
    private final TransactionStatusHistoryRepository historyRepository;
    private final PaymentTokenGenerator tokenGenerator;
    private final Clock clock;

    @Value("${psp.transactions.payment-window:PT15M}")
    private Duration paymentWindow;

    @Transactional
    InitializationResult findOrCreate(UUID merchantId, ValidatedOrder order) {
        Optional<PspTransaction> existing =
                transactionRepository.findByMerchantIdAndMerchantOrderId(merchantId, order.merchantOrderId());
        if (existing.isPresent()) {
            return replay(existing.get(), order);
        }

        Instant now = clock.instant();
        Duration window = paymentWindow.compareTo(MAX_PAYMENT_WINDOW) > 0 ? MAX_PAYMENT_WINDOW : paymentWindow;

        PspTransaction transaction = PspTransaction.create(
                merchantId, order.merchantOrderId(), order.amount(), order.currency(),
                order.merchantTimestamp(), tokenGenerator.generate(), now.plus(window), now);

        // Flush now so a unique-constraint violation surfaces here, inside this method.
        transactionRepository.saveAndFlush(transaction);
        historyRepository.save(new TransactionStatusHistory(
                transaction.getId(), null, TransactionStatus.CREATED, StatusChangeSource.MERCHANT_INIT, now));

        return new InitializationResult(transaction, true);
    }

    /** Same order again: return the stored transaction, but never accept a different amount. */
    private InitializationResult replay(PspTransaction existing, ValidatedOrder order) {
        if (!existing.hasSameAmountAs(order.amount(), order.currency())) {
            throw TransactionException.orderConflict();
        }
        return new InitializationResult(existing, false);
    }
}