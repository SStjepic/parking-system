package rs.ac.uns.sep.team15.psp.bank.service;

import java.util.UUID;

import rs.ac.uns.sep.team15.psp.bank.dto.BankInitRequest;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;

/** Result of step 1: either a ready redirect URL, or the request that still has to be sent to the bank. */
public record BankPaymentSession(UUID transactionId, PaymentMethodCode method,
                                 String redirectUrl, BankInitRequest request) {

    static BankPaymentSession redirect(UUID transactionId, PaymentMethodCode method, String redirectUrl) {
        return new BankPaymentSession(transactionId, method, redirectUrl, null);
    }

    static BankPaymentSession callBank(UUID transactionId, PaymentMethodCode method, BankInitRequest request) {
        return new BankPaymentSession(transactionId, method, null, request);
    }

    public boolean needsBankCall() {
        return redirectUrl == null;
    }
}