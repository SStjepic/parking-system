package rs.ac.uns.sep.team15.psp.transactions.dto;

import java.math.BigDecimal;

import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;

/** redirectUrl is where the browser goes next (bank page). It stays null until the bank step exists. */
public record SelectMethodResponse(
        TransactionStatus status,
        PaymentMethodCode method,
        String redirectUrl,
        BigDecimal providerAmount,
        String providerCurrency) {

    public SelectMethodResponse(TransactionStatus status, PaymentMethodCode method, String redirectUrl) {
        this(status, method, redirectUrl, null, null);
    }
}