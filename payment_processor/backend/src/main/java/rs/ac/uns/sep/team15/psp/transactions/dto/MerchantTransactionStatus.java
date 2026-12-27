package rs.ac.uns.sep.team15.psp.transactions.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;

public record MerchantTransactionStatus(String merchantOrderId, UUID pspTransactionId, TransactionStatus status,
        BigDecimal amount, String currency, Instant occurredAt) {
}
