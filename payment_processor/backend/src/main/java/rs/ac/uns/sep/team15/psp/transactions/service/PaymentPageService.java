package rs.ac.uns.sep.team15.psp.transactions.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.bank.client.BankPaymentClient;
import rs.ac.uns.sep.team15.psp.bank.dto.BankInitResponse;
import rs.ac.uns.sep.team15.psp.bank.exception.BankRejectedException;
import rs.ac.uns.sep.team15.psp.bank.exception.BankUnavailableException;
import rs.ac.uns.sep.team15.psp.bank.service.BankPaymentInitializer;
import rs.ac.uns.sep.team15.psp.bank.service.BankPaymentSession;
import rs.ac.uns.sep.team15.psp.merchant.Merchant;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.paypal.service.PayPalPaymentService;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethod;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodRepository;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodService;
import rs.ac.uns.sep.team15.psp.transactions.dto.PaymentMethodOption;
import rs.ac.uns.sep.team15.psp.transactions.dto.PaymentPageResponse;
import rs.ac.uns.sep.team15.psp.transactions.dto.PaymentStatusResponse;
import rs.ac.uns.sep.team15.psp.transactions.dto.SelectMethodResponse;
import rs.ac.uns.sep.team15.psp.transactions.exception.TransactionException;
import rs.ac.uns.sep.team15.psp.transactions.mapper.TransactionMapper;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.StatusChangeSource;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatusHistory;
import rs.ac.uns.sep.team15.psp.transactions.repository.PspTransactionRepository;

/** Use cases behind the buyer-facing payment page. Everything is looked up by payment token. */
@Service
@Slf4j
@RequiredArgsConstructor
public class PaymentPageService {

    private final PspTransactionRepository transactionRepository;
    private final BankPaymentInitializer bankPaymentInitializer;
    private final BankPaymentClient bankPaymentClient;
    private final MerchantRepository merchantRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final PaymentMethodService paymentMethodService;
    private final PayPalPaymentService payPalPaymentService;
    private final ReturnUrlResolver returnUrlResolver;
    private final TransactionMapper mapper;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PaymentPageResponse getPage(String token) {
        PspTransaction tx = transactionRepository.findByPaymentToken(token)
                .orElseThrow(TransactionException::notFound);
        TransactionStatus status = tx.effectiveStatus(clock.instant());

        String merchantName = merchantRepository.findById(tx.getMerchantId())
                .map(Merchant::getName)
                .orElseThrow(() -> new IllegalStateException("Merchant missing for transaction " + tx.getId()));

        // Methods are offered only while the buyer can still choose one.
        List<PaymentMethodOption> methods =
                status == TransactionStatus.CREATED ? availableMethods(tx.getMerchantId()) : List.of();

        return new PaymentPageResponse(merchantName, mapper.formatAmount(tx), tx.getCurrency(),
                status, tx.getExpiresAt(), methods, tx.getPaymentMethod());
    }

    // Deliberately NOT @Transactional: the bank call must never hold a database connection or a row lock.
    public SelectMethodResponse selectMethod(String token, PaymentMethodCode method) {
        if (method == PaymentMethodCode.PAYPAL) {
            return payPalPaymentService.begin(token);
        }
        // Step 1 (short transaction): validate, go PENDING, store STAN + timestamp.
        BankPaymentSession session = bankPaymentInitializer.begin(token, method);
        if (!session.needsBankCall()) {
            return new SelectMethodResponse(TransactionStatus.PENDING, session.method(), session.redirectUrl());
        }

        try {
            // Step 2 (no transaction): signed call to the bank.
            BankInitResponse form = bankPaymentClient.createPayment(session.request());
            // Step 3 (short transaction): store the bank's answer.
            String redirectUrl = bankPaymentInitializer.complete(session.transactionId(), form);
            return new SelectMethodResponse(TransactionStatus.PENDING, session.method(), redirectUrl);
        } catch (BankRejectedException e) {
            log.warn("Bank rejected payment for transaction {}: {}", session.transactionId(), e.getMessage());
            bankPaymentInitializer.failRejected(session.transactionId());
            throw TransactionException.paymentProviderRejected();
        } catch (BankUnavailableException e) {
            // Outcome unknown: the transaction stays PENDING and a repeated click retries with the same STAN.
            log.warn("Bank unavailable for transaction {}: {}", session.transactionId(), e.getMessage());
            throw TransactionException.paymentProviderUnavailable();
        }
    }

    @Transactional(readOnly = true)
    public PaymentStatusResponse getStatus(String token) {
        PspTransaction tx = transactionRepository.findByPaymentToken(token)
                .orElseThrow(TransactionException::notFound);
        TransactionStatus status = tx.effectiveStatus(clock.instant());

        String redirectUrl = status.isFinal() ? returnUrlResolver.resolve(tx, status) : null;
        return new PaymentStatusResponse(status, status.isFinal(), redirectUrl);
    }


    private List<PaymentMethodOption> availableMethods(UUID merchantId) {
        Set<PaymentMethodCode> available = new HashSet<>(paymentMethodService.availableCodes(merchantId));
        return paymentMethodRepository.findAll().stream()
                .filter(m -> available.contains(m.getCode()))
                .sorted(Comparator.comparing(PaymentMethod::getCode))
                .map(m -> new PaymentMethodOption(m.getCode(), m.getName()))
                .toList();
    }
}