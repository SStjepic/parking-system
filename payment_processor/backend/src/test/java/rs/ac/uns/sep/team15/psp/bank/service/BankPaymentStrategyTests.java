package rs.ac.uns.sep.team15.psp.bank.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.psp.bank.client.BankPaymentClient;
import rs.ac.uns.sep.team15.psp.bank.dto.BankInitRequest;
import rs.ac.uns.sep.team15.psp.bank.dto.BankInitResponse;
import rs.ac.uns.sep.team15.psp.bank.exception.BankRejectedException;
import rs.ac.uns.sep.team15.psp.bank.exception.BankUnavailableException;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.transactions.dto.SelectMethodResponse;
import rs.ac.uns.sep.team15.psp.transactions.exception.TransactionException;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BankPaymentStrategyTests {

    @Test
    void callsBankOutsideInitializerTransactionsAndPersistsItsResponse() {
        String token = "payment-token";
        UUID transactionId = UUID.randomUUID();
        BankInitRequest request = new BankInitRequest("merchant", "tax", "10.00", "RSD",
                "stan", Instant.parse("2026-01-01T00:00:00Z").toString(), "CARD", "http://localhost/return");
        BankInitResponse bankResponse = new BankInitResponse("payment", "https://bank/payment", "PENDING",
                Instant.parse("2026-01-01T00:15:00Z"), new BigDecimal("10.00"), "RSD", null, null);
        BankPaymentInitializer initializer = mock(BankPaymentInitializer.class);
        BankPaymentClient client = mock(BankPaymentClient.class);
        when(initializer.begin(token, PaymentMethodCode.CARD))
                .thenReturn(BankPaymentSession.callBank(transactionId, PaymentMethodCode.CARD, request));
        when(client.createPayment(request)).thenReturn(bankResponse);
        when(initializer.complete(transactionId, bankResponse)).thenReturn("https://bank/payment");

        SelectMethodResponse response = new BankPaymentStrategy(initializer, client)
                .begin(token, PaymentMethodCode.CARD);

        assertThat(response.status()).isEqualTo(TransactionStatus.PENDING);
        assertThat(response.method()).isEqualTo(PaymentMethodCode.CARD);
        assertThat(response.redirectUrl()).isEqualTo("https://bank/payment");
        verify(initializer).complete(transactionId, bankResponse);
    }

    @Test
    void definitivelyRejectedBankRequestSettlesThePendingTransaction() {
        String token = "payment-token";
        UUID transactionId = UUID.randomUUID();
        BankInitRequest request = new BankInitRequest("merchant", "tax", "10.00", "RSD",
                "stan", "2026-01-01T00:00:00Z", "QR", "http://localhost/return");
        BankPaymentInitializer initializer = mock(BankPaymentInitializer.class);
        BankPaymentClient client = mock(BankPaymentClient.class);
        when(initializer.begin(token, PaymentMethodCode.QR))
                .thenReturn(BankPaymentSession.callBank(transactionId, PaymentMethodCode.QR, request));
        when(client.createPayment(request)).thenThrow(new BankRejectedException("rejected"));

        assertThatThrownBy(() -> new BankPaymentStrategy(initializer, client)
                .begin(token, PaymentMethodCode.QR))
                .isInstanceOf(TransactionException.class);

        verify(initializer).failRejected(transactionId);
    }

    @Test
    void unavailableBankRequestRemainsRetryable() {
        String token = "payment-token";
        UUID transactionId = UUID.randomUUID();
        BankInitRequest request = new BankInitRequest("merchant", "tax", "10.00", "RSD",
                "stan", "2026-01-01T00:00:00Z", "CARD", "http://localhost/return");
        BankPaymentInitializer initializer = mock(BankPaymentInitializer.class);
        BankPaymentClient client = mock(BankPaymentClient.class);
        when(initializer.begin(token, PaymentMethodCode.CARD))
                .thenReturn(BankPaymentSession.callBank(transactionId, PaymentMethodCode.CARD, request));
        when(client.createPayment(request)).thenThrow(new BankUnavailableException("unavailable"));

        assertThatThrownBy(() -> new BankPaymentStrategy(initializer, client)
                .begin(token, PaymentMethodCode.CARD))
                .isInstanceOf(TransactionException.class);

        verify(initializer, never()).failRejected(transactionId);
        verify(initializer, never()).complete(org.mockito.ArgumentMatchers.eq(transactionId),
                org.mockito.ArgumentMatchers.any());
    }
}
