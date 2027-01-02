package rs.ac.uns.sep.team15.psp.paypal.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodSecretCipher;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodService;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalCaptureResult;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalCredentials;
import rs.ac.uns.sep.team15.psp.paypal.model.PayPalCurrencyQuote;
import rs.ac.uns.sep.team15.psp.paypal.model.PayPalPayment;
import rs.ac.uns.sep.team15.psp.paypal.repository.PayPalPaymentRepository;
import rs.ac.uns.sep.team15.psp.transactions.exception.TransactionException;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.StatusChangeSource;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatusHistory;
import rs.ac.uns.sep.team15.psp.transactions.repository.PspTransactionRepository;
import rs.ac.uns.sep.team15.psp.transactions.repository.TransactionStatusHistoryRepository;
import rs.ac.uns.sep.team15.psp.transactions.service.PaymentOutcomeService;

@Service
@RequiredArgsConstructor
@Slf4j
public class PayPalPaymentInitializer {

    private final PspTransactionRepository transactionRepository;
    private final PayPalPaymentRepository paypalPaymentRepository;
    private final TransactionStatusHistoryRepository historyRepository;
    private final PaymentMethodService paymentMethodService;
    private final PaymentMethodSecretCipher secretCipher;
    private final PaymentOutcomeService outcomes;
    private final Clock clock;

    @Transactional
    public PayPalPaymentSession begin(String token) {
        PspTransaction transaction = transactionRepository.findByPaymentTokenForUpdate(token)
                .orElseThrow(TransactionException::notFound);

        Instant now = clock.instant();
        if (transaction.getStatus() == TransactionStatus.PENDING
                && PaymentMethodCode.PAYPAL.equals(transaction.getPaymentMethod())) {
            return session(transaction, loadPayment(transaction), true);
        }

        TransactionStatus status = transaction.effectiveStatus(now);
        if (status == TransactionStatus.EXPIRED) {
            throw TransactionException.expired();
        }
        if (status != TransactionStatus.CREATED
                || !paymentMethodService.availableCodes(transaction.getMerchantId())
                .contains(PaymentMethodCode.PAYPAL)) {
            throw TransactionException.methodNotAvailable();
        }

        Map<String, String> credentialsConfig = paymentMethodService.configurationForTransaction(
                transaction.getMerchantId(), PaymentMethodCode.PAYPAL);
        String credentialsEnc = secretCipher.encrypt(Map.of(
                "clientId", credentialsConfig.get("clientId"),
                "clientSecret", credentialsConfig.get("clientSecret")));

        TransactionStatus previous = transaction.getStatus();
        transaction.selectMethod(PaymentMethodCode.PAYPAL, now);
        historyRepository.save(new TransactionStatusHistory(
                transaction.getId(), previous, transaction.getStatus(), StatusChangeSource.METHOD_SELECTED, now));
        PayPalPayment payment = paypalPaymentRepository.save(
                PayPalPayment.create(transaction, credentialsEnc, now));
        return session(transaction, payment, true);
    }

    @Transactional
    public PayPalPaymentSession storeQuote(UUID transactionId, PayPalCurrencyQuote quote) {
        PspTransaction transaction = transactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(TransactionException::notFound);
        PayPalPayment payment = loadPayment(transaction);
        if (transaction.getStatus() != TransactionStatus.PENDING
                || !PaymentMethodCode.PAYPAL.equals(transaction.getPaymentMethod())) {
            throw TransactionException.invalidState();
        }
        payment.attachQuote(quote, clock.instant());
        return session(transaction, payment, true);
    }

    @Transactional
    public PayPalPaymentSession attachOrder(UUID transactionId, String orderId, String approvalUrl) {
        PspTransaction transaction = transactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(TransactionException::notFound);
        PayPalPayment payment = loadPayment(transaction);
        if (transaction.getStatus() != TransactionStatus.PENDING
                || !PaymentMethodCode.PAYPAL.equals(transaction.getPaymentMethod())
                || !payment.hasQuote()) {
            throw TransactionException.invalidState();
        }
        payment.attachOrder(orderId, approvalUrl, clock.instant());
        return session(transaction, payment, false);
    }

    @Transactional
    public PayPalCaptureSession beginCapture(String token, String orderId) {
        PspTransaction transaction = transactionRepository.findByPaymentTokenForUpdate(token)
                .orElseThrow(TransactionException::notFound);
        if (!PaymentMethodCode.PAYPAL.equals(transaction.getPaymentMethod())) {
            throw TransactionException.invalidState();
        }

        PayPalPayment payment = loadPayment(transaction);
        if (!payment.hasOrder() || !payment.getPaypalOrderId().equals(orderId)) {
            throw TransactionException.invalidState();
        }
        if (transaction.getStatus() != TransactionStatus.PENDING || payment.isCancelled()) {
            return captureSession(transaction, payment, null, true);
        }

        PayPalCredentials credentials = credentials(secretCipher.decrypt(payment.getCredentialsEnc()));
        return captureSession(transaction, payment, credentials, false);
    }

    @Transactional
    public TransactionStatus completeCapture(UUID transactionId, PayPalCaptureResult result) {
        PspTransaction transaction = transactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(TransactionException::notFound);
        PayPalPayment payment = loadPayment(transaction);
        Instant now = clock.instant();
        if (!result.completed()) {
            return transaction.getStatus();
        }

        payment.recordCapture(result.captureId(), now);
        if (payment.isCancelled()) {
            payment.discardCredentials(now);
            log.warn("PayPal reported a capture after buyer cancellation for transaction {}", transactionId);
            return transaction.getStatus();
        }

        payment.discardCredentials(now);
        outcomes.confirmSuccess(transaction, null,
                result.occurredAt() == null ? now : result.occurredAt(), now, StatusChangeSource.PAYPAL_CAPTURED);
        return transaction.getStatus();
    }

    @Transactional
    public void failProvider(UUID transactionId) {
        PspTransaction transaction = transactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(TransactionException::notFound);
        if (transaction.getStatus() != TransactionStatus.PENDING) {
            return;
        }
        PayPalPayment payment = loadPayment(transaction);
        Instant now = clock.instant();
        payment.discardCredentials(now);
        outcomes.settle(transaction, TransactionStatus.ERROR, now, StatusChangeSource.PAYPAL_PROVIDER_REJECTED);
    }

    @Transactional
    public TransactionStatus cancel(String token, String orderId) {
        PspTransaction transaction = transactionRepository.findByPaymentTokenForUpdate(token)
                .orElseThrow(TransactionException::notFound);
        if (!PaymentMethodCode.PAYPAL.equals(transaction.getPaymentMethod())) {
            throw TransactionException.invalidState();
        }
        PayPalPayment payment = loadPayment(transaction);
        if (!payment.hasOrder() || !payment.getPaypalOrderId().equals(orderId)) {
            throw TransactionException.invalidState();
        }
        if (transaction.getStatus() != TransactionStatus.PENDING) {
            return transaction.getStatus();
        }

        Instant now = clock.instant();
        payment.markCancelled(now);
        outcomes.settle(transaction, TransactionStatus.FAILED, now, StatusChangeSource.PAYPAL_BUYER_CANCELLED);
        return transaction.getStatus();
    }

    private PayPalPaymentSession session(PspTransaction transaction, PayPalPayment payment,
                                          boolean includeCredentials) {
        PayPalCredentials credentials = includeCredentials && !payment.hasOrder()
                ? credentials(secretCipher.decrypt(payment.getCredentialsEnc()))
                : null;
        return new PayPalPaymentSession(
                transaction.getId(),
                transaction.getPaymentToken(),
                transaction.getAmount(),
                transaction.getCurrency(),
                credentials,
                payment.getCreateRequestId(),
                payment.getCaptureRequestId(),
                quote(payment),
                payment.getPaypalOrderId(),
                payment.getApprovalUrl());
    }

    private PayPalCaptureSession captureSession(PspTransaction transaction, PayPalPayment payment,
                                                 PayPalCredentials credentials, boolean alreadyFinal) {
        return new PayPalCaptureSession(
                transaction.getId(),
                payment.getPaypalOrderId(),
                payment.getCreateRequestId(),
                payment.getCaptureRequestId(),
                transaction.getId().toString(),
                credentials,
                quote(payment),
                alreadyFinal);
    }

    private PayPalCurrencyQuote quote(PayPalPayment payment) {
        if (!payment.hasQuote()) {
            return null;
        }
        return new PayPalCurrencyQuote(payment.getProviderAmount(), payment.getProviderCurrency(),
                payment.getSourceRateToRsd(), payment.getTargetRateToRsd());
    }

    private PayPalCredentials credentials(Map<String, String> config) {
        String clientId = config.get("clientId");
        String clientSecret = config.get("clientSecret");
        if (clientId == null || clientSecret == null) {
            throw new IllegalStateException("PayPal credentials are missing for the pending transaction");
        }
        return new PayPalCredentials(clientId, clientSecret);
    }

    private PayPalPayment loadPayment(PspTransaction transaction) {
        return paypalPaymentRepository.findByTransactionIdForUpdate(transaction.getId())
                .orElseThrow(() -> new IllegalStateException(
                        "PayPal payment missing for transaction " + transaction.getId()));
    }
}
