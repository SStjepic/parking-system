package rs.ac.uns.sep.team15.psp.transactions.service;

import java.math.BigDecimal;
import java.util.UUID;

public record RefundJob(UUID refundRequestId, UUID transactionId, String globalTransactionId,
                        BigDecimal amount, String currency) {
}