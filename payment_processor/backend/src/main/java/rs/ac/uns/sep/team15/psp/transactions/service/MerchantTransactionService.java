package rs.ac.uns.sep.team15.psp.transactions.service;

import java.util.UUID;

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