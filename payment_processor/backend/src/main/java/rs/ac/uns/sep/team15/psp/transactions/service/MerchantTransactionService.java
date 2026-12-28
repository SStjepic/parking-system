package rs.ac.uns.sep.team15.psp.transactions.service;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;
import rs.ac.uns.sep.team15.psp.bank.model.BankPayment;
import rs.ac.uns.sep.team15.psp.bank.repository.BankPaymentRepository;
import rs.ac.uns.sep.team15.psp.transactions.dto.MerchantTransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.exception.TransactionException;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.repository.PspTransactionRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.transactions.dto.InitTransactionRequest;
import rs.ac.uns.sep.team15.psp.transactions.mapper.TransactionMapper;

/** Use case: a merchant initializes a transaction for one of its orders (idempotent). */
@Service
@RequiredArgsConstructor
public class MerchantTransactionService {

    private final OrderRequestValidator validator;
    private final TransactionInitializer initializer;
    private final TransactionMapper mapper;

    private final PspTransactionRepository transactions;
    private final BankPaymentRepository bankPayments;
    private final Clock clock;

    @Transactional
    public MerchantTransactionStatus status(UUID merchantId, String merchantOrderId) {
        var tx = transactions.findByMerchantIdAndMerchantOrderIdForUpdate(merchantId, merchantOrderId)
                .orElseThrow(TransactionException::notFound);
        var status = tx.effectiveStatus(clock.instant());
        Instant occurredAt = tx.getUpdatedAt();
        if (status == TransactionStatus.SUCCESS) {
            occurredAt = bankPayments.findByTransactionId(tx.getId()).map(BankPayment::getAcquirerTimestamp)
                    .orElse(tx.getUpdatedAt());
        } else if (status != tx.getStatus()) {
            occurredAt = tx.getExpiresAt();
        }
        return new MerchantTransactionStatus(tx.getMerchantOrderId(), tx.getId(), status,
                tx.getAmount(), tx.getCurrency(), occurredAt);
    }

    // Intentionally not @Transactional: the retry below needs a fresh database transaction.
    public InitTransactionOutcome initTransaction(UUID merchantId, InitTransactionRequest request) {
        ValidatedOrder order = validator.validate(request);

        InitializationResult result;
        try {
            result = initializer.findOrCreate(merchantId, order);
        } catch (DataIntegrityViolationException e) {
            // Two requests for the same order raced; the unique constraint picked a winner.
            // Read it back: the loser gets the winner's transaction as a replay.
            result = initializer.findOrCreate(merchantId, order);
        }

        return new InitTransactionOutcome(mapper.toInitResponse(result.transaction()), result.created());
    }
}