package rs.ac.uns.sep.team15.psp.transactions.dto;

import java.time.Instant;

import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;

public record InitTransactionResponse(
        String pspTransactionId,
        String merchantOrderId,
        TransactionStatus status,
        String amount,           // decimal string with the currency's minor-unit digits
        String currency,
        String paymentUrl,       // null once the status is final
        Instant expiresAt) {}