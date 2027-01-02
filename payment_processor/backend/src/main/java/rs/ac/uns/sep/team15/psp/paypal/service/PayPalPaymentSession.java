package rs.ac.uns.sep.team15.psp.paypal.service;

import java.math.BigDecimal;
import java.util.UUID;

import rs.ac.uns.sep.team15.psp.paypal.client.PayPalCredentials;
import rs.ac.uns.sep.team15.psp.paypal.model.PayPalCurrencyQuote;

public record PayPalPaymentSession(
        UUID transactionId,
        String paymentToken,
        BigDecimal originalAmount,
        String originalCurrency,
        PayPalCredentials credentials,
        String createRequestId,
        String captureRequestId,
        PayPalCurrencyQuote quote,
        String orderId,
        String approvalUrl) {

    public boolean hasQuote() {
        return quote != null;
    }

    public boolean hasOrder() {
        return orderId != null;
    }
}
