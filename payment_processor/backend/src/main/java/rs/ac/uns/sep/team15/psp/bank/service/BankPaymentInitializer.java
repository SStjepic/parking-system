package rs.ac.uns.sep.team15.psp.bank.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.bank.config.BankProperties;
import rs.ac.uns.sep.team15.psp.bank.dto.BankInitRequest;
import rs.ac.uns.sep.team15.psp.bank.dto.BankInitResponse;
import rs.ac.uns.sep.team15.psp.bank.model.BankPayment;
import rs.ac.uns.sep.team15.psp.bank.repository.BankPaymentRepository;
import rs.ac.uns.sep.team15.psp.merchant.Merchant;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodService;
import rs.ac.uns.sep.team15.psp.transactions.exception.TransactionException;
import rs.ac.uns.sep.team15.psp.transactions.mapper.TransactionMapper;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.StatusChangeSource;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatusHistory;
import rs.ac.uns.sep.team15.psp.transactions.repository.PspTransactionRepository;
import rs.ac.uns.sep.team15.psp.transactions.repository.TransactionStatusHistoryRepository;

/**
 * The two short database steps around the bank call:
 *   begin()    - validates, moves the transaction to PENDING, stores STAN + timestamp (committed BEFORE the call)
 *   complete() - stores the bank's answer
 * The HTTP call itself happens between them, outside any transaction.
 */
@Service
@RequiredArgsConstructor
public class BankPaymentInitializer {

    private static final Set<PaymentMethodCode> BANK_METHODS =
            EnumSet.of(PaymentMethodCode.CARD, PaymentMethodCode.QR);

    private final PspTransactionRepository transactionRepository;
    private final MerchantWebhookOutbox webhookOutbox;
    private final TransactionStatusHistoryRepository historyRepository;
    private final BankPaymentRepository bankPaymentRepository;
    private final MerchantRepository merchantRepository;
    private final PaymentMethodService paymentMethodService;
    private final TransactionMapper transactionMapper;
    private final BankProperties bankProperties;
    private final Clock clock;

    @Value("${psp.frontend-base-url}")
    private String frontendBaseUrl;

    @Transactional
    public BankPaymentSession begin(String token, PaymentMethodCode method) {
        PspTransaction tx = transactionRepository.findByPaymentTokenForUpdate(token)
                .orElseThrow(TransactionException::notFound);

        // Double click or refresh with the same method: continue where the first request stopped.
        if (tx.getStatus() == TransactionStatus.PENDING && tx.getPaymentMethod() == method) {
            return resume(tx);
        }

        Instant now = clock.instant();
        TransactionStatus status = tx.effectiveStatus(now);
        if (status == TransactionStatus.EXPIRED) {
            throw TransactionException.expired();
        }
        if (status != TransactionStatus.CREATED) {
            throw TransactionException.invalidState();
        }
        if (!BANK_METHODS.contains(method)
                || !paymentMethodService.availableCodes(tx.getMerchantId()).contains(method)) {
            throw TransactionException.methodNotAvailable();
        }

        String taxId = sellerTaxId(tx.getMerchantId());

        TransactionStatus previous = tx.getStatus();
        tx.selectMethod(method, now);
        historyRepository.save(new TransactionStatusHistory(
                tx.getId(), previous, tx.getStatus(), StatusChangeSource.METHOD_SELECTED, now));

        // Millisecond precision: the same value must survive the database round trip unchanged,
        // because the bank uses it (with STAN) as the idempotency key.
        BankPayment payment = bankPaymentRepository.save(BankPayment.create(
                tx.getId(), stanFor(tx), now.truncatedTo(ChronoUnit.MILLIS), now));

        return BankPaymentSession.callBank(tx.getId(), method, buildRequest(tx, payment, method, taxId));
    }

    @Transactional
    public String complete(UUID transactionId, BankInitResponse form) {
        PspTransaction tx = transactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(TransactionException::notFound);
        BankPayment payment = loadPayment(tx);

        // A parallel request may have stored the same (idempotent) answer already.
        if (!payment.hasPaymentForm()) {
            payment.attachForm(form.paymentId(), form.paymentUrl(), form.expiresAt(),
                    form.amountRsd(), form.exchangeRate(), clock.instant());
        }
        if (tx.getStatus() != TransactionStatus.PENDING) {
            throw TransactionException.invalidState();
        }
        return payment.getPaymentUrl();
    }

    /** The bank definitively refused the PSP's request: nothing can be paid, so the transaction is ERROR. */
    @Transactional
    public void failRejected(UUID transactionId) {
        PspTransaction tx = transactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(TransactionException::notFound);
        if (tx.getStatus() != TransactionStatus.PENDING) {
            return;
        }
        Instant now = clock.instant();
        TransactionStatus previous = tx.getStatus();
        tx.changeStatus(TransactionStatus.ERROR, now);
        historyRepository.save(new TransactionStatusHistory(
                tx.getId(), previous, tx.getStatus(), StatusChangeSource.BANK_INIT_REJECTED, now));
        webhookOutbox.enqueue(tx, null, now);
    }

    private BankPaymentSession resume(PspTransaction tx) {
        BankPayment payment = loadPayment(tx);
        if (payment.hasPaymentForm()) {
            return BankPaymentSession.redirect(tx.getId(), tx.getPaymentMethod(), payment.getPaymentUrl());
        }
        // The first request never stored the bank's answer. Repeat the call with the SAME STAN and timestamp.
        String taxId = sellerTaxId(tx.getMerchantId());
        return BankPaymentSession.callBank(tx.getId(), tx.getPaymentMethod(),
                buildRequest(tx, payment, tx.getPaymentMethod(), taxId));
    }

    private BankInitRequest buildRequest(PspTransaction tx, BankPayment payment,
                                         PaymentMethodCode method, String taxId) {
        return new BankInitRequest(
                bankProperties.merchantId(),
                taxId,
                transactionMapper.formatAmount(tx),
                tx.getCurrency(),
                payment.getStan(),
                payment.getPspTimestamp().toString(),
                method.name(),
                returnUrl(tx));
    }

    /** Built on the server from our own configuration, never from request data. */
    private String returnUrl(PspTransaction tx) {
        return UriComponentsBuilder.fromUriString(frontendBaseUrl)
                .pathSegment("pay", tx.getPaymentToken(), "return")
                .build()
                .toUriString();
    }

    /** UUID without dashes: exactly 32 characters of [0-9a-f], within the bank's STAN rules. */
    private String stanFor(PspTransaction tx) {
        return tx.getId().toString().replace("-", "");
    }

    private String sellerTaxId(UUID merchantId) {
        return merchantRepository.findById(merchantId)
                .map(Merchant::getTaxId)
                .filter(taxId -> !taxId.isBlank())
                .orElseThrow(TransactionException::merchantNotConfigured);
    }

    private BankPayment loadPayment(PspTransaction tx) {
        return bankPaymentRepository.findByTransactionId(tx.getId())
                .orElseThrow(() -> new IllegalStateException("Bank payment missing for transaction " + tx.getId()));
    }
}