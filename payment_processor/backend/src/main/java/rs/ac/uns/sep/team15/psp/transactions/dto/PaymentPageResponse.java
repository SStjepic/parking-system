package rs.ac.uns.sep.team15.psp.transactions.dto;

import java.time.Instant;
import java.util.List;

import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;

/** Everything the payment page needs, and nothing internal (no merchant or user ids, no URLs). */
public record PaymentPageResponse(
        String merchantName,
        String amount,
        String currency,
        TransactionStatus status,
        Instant expiresAt,
        List<PaymentMethodOption> methods,
        PaymentMethodCode selectedMethod) {}