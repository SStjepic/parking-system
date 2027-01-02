package rs.ac.uns.sep.team15.psp.paypal.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import rs.ac.uns.sep.team15.psp.payment.PaymentMethodSecretCipher;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodService;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalCaptureResult;
import rs.ac.uns.sep.team15.psp.paypal.model.PayPalCurrencyQuote;
import rs.ac.uns.sep.team15.psp.paypal.model.PayPalPayment;
import rs.ac.uns.sep.team15.psp.paypal.repository.PayPalPaymentRepository;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.repository.PspTransactionRepository;
import rs.ac.uns.sep.team15.psp.transactions.repository.TransactionStatusHistoryRepository;
import rs.ac.uns.sep.team15.psp.transactions.service.PaymentOutcomeService;
import rs.ac.uns.sep.team15.psp.webhook.service.MerchantWebhookOutbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PayPalPaymentInitializerTests {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void buyerCancellationRemainsFinalIfAConcurrentCaptureReturnsLater() {
        Fixture fixture = new Fixture();

        TransactionStatus status = fixture.initializer.cancel("payment-token", "ORDER123");
        fixture.initializer.completeCapture(
                fixture.transaction.getId(), new PayPalCaptureResult("CAPTURE123", NOW, true));

        assertThat(status).isEqualTo(TransactionStatus.FAILED);
        assertThat(fixture.transaction.getStatus()).isEqualTo(TransactionStatus.FAILED);
        assertThat(fixture.payment.isCancelled()).isTrue();
        assertThat(fixture.payment.getCaptureId()).isEqualTo("CAPTURE123");
        assertThat(fixture.payment.getCredentialsEnc()).isNull();
        verify(fixture.webhookOutbox, times(1)).enqueue(fixture.transaction, null, NOW);
    }

    @Test
    void verifiedCaptureSettlesSuccessAndDiscardsCredentialSnapshot() {
        Fixture fixture = new Fixture();

        fixture.initializer.completeCapture(
                fixture.transaction.getId(), new PayPalCaptureResult("CAPTURE123", NOW, true));

        assertThat(fixture.transaction.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(fixture.payment.getCaptureId()).isEqualTo("CAPTURE123");
        assertThat(fixture.payment.getCredentialsEnc()).isNull();
        verify(fixture.webhookOutbox, times(1)).enqueue(fixture.transaction, null, NOW);
    }

    private static final class Fixture {
        private final PspTransaction transaction = PspTransaction.create(
                UUID.randomUUID(), "merchant-order", new BigDecimal("100.00"), "RSD",
                NOW, "payment-token", NOW.plusSeconds(900), NOW);
        private final PayPalPayment payment = PayPalPayment.create(
                transaction, "encrypted-credentials", NOW);
        private final PspTransactionRepository transactions = mock(PspTransactionRepository.class);
        private final PayPalPaymentRepository paypalPayments = mock(PayPalPaymentRepository.class);
        private final TransactionStatusHistoryRepository history = mock(TransactionStatusHistoryRepository.class);
        private final PaymentMethodService paymentMethods = mock(PaymentMethodService.class);
        private final PaymentMethodSecretCipher secretCipher = mock(PaymentMethodSecretCipher.class);
        private final MerchantWebhookOutbox webhookOutbox = mock(MerchantWebhookOutbox.class);
        private final PayPalPaymentInitializer initializer;

        private Fixture() {
            ReflectionTestUtils.setField(transaction, "id", UUID.randomUUID());
            transaction.selectMethod(PaymentMethodCode.PAYPAL, NOW);
            payment.attachQuote(new PayPalCurrencyQuote(
                    new BigDecimal("0.85"), "USD", BigDecimal.ONE, new BigDecimal("117.50000000")), NOW);
            payment.attachOrder("ORDER123", "https://www.sandbox.paypal.com/checkoutnow", NOW);

            when(transactions.findByPaymentTokenForUpdate("payment-token")).thenReturn(Optional.of(transaction));
            when(transactions.findByIdForUpdate(transaction.getId())).thenReturn(Optional.of(transaction));
            when(paypalPayments.findByTransactionIdForUpdate(transaction.getId())).thenReturn(Optional.of(payment));

            PaymentOutcomeService outcomes = new PaymentOutcomeService(history, webhookOutbox);
            initializer = new PayPalPaymentInitializer(
                    transactions, paypalPayments, history, paymentMethods, secretCipher, outcomes,
                    Clock.fixed(NOW, ZoneOffset.UTC));
        }
    }
}
