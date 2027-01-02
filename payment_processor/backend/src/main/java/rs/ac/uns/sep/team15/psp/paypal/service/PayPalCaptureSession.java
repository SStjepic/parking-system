package rs.ac.uns.sep.team15.psp.paypal.service;

import java.util.UUID;

import rs.ac.uns.sep.team15.psp.paypal.client.PayPalCredentials;
import rs.ac.uns.sep.team15.psp.paypal.model.PayPalCurrencyQuote;

public record PayPalCaptureSession(
        UUID transactionId,
        String orderId,
        String createRequestId,
        String captureRequestId,
        String transactionReference,
        PayPalCredentials credentials,
        PayPalCurrencyQuote quote,
        boolean alreadyFinal) {}
