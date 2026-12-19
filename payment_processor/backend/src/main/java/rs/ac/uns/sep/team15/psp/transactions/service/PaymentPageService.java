package rs.ac.uns.sep.team15.psp.transactions.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.merchant.Merchant;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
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
import rs.ac.uns.sep.team15.psp.transactions.repository.TransactionStatusHistoryRepository;

/** Use cases behind the buyer-facing payment page. Everything is looked up by payment token. */
@Service
@RequiredArgsConstructor
public class PaymentPageService {

    private final PspTransactionRepository transactionRepository;
    private final TransactionStatusHistoryRepository historyRepository;
    private final MerchantRepository merchantRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final PaymentMethodService paymentMethodService;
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
                status, tx.getExpiresAt(), methods);
    }

    @Transactional
    public SelectMethodResponse selectMethod(String token, PaymentMethodCode method) {
        PspTransaction tx = transactionRepository.findByPaymentTokenForUpdate(token)
                .orElseThrow(TransactionException::notFound);

        // Double click or page refresh: same method already chosen, so answer the same way.
        if (tx.getStatus() == TransactionStatus.PENDING && tx.getPaymentMethod() == method) {
            return toSelectResponse(tx);
        }

        Instant now = clock.instant();
        TransactionStatus status = tx.effectiveStatus(now);
        if (status == TransactionStatus.EXPIRED) {
            throw TransactionException.expired();
        }
        if (status != TransactionStatus.CREATED) {
            throw TransactionException.invalidState();
        }
        if (!paymentMethodService.availableCodes(tx.getMerchantId()).contains(method)) {
            throw TransactionException.methodNotAvailable();
        }

        TransactionStatus previous = tx.getStatus();
        tx.selectMethod(method, now);
        historyRepository.save(new TransactionStatusHistory(
                tx.getId(), previous, tx.getStatus(), StatusChangeSource.METHOD_SELECTED, now));

        // NEXT STEP: call the payment plugin / bank here to obtain the redirect URL,
        // and move the transaction to ERROR if the bank rejects the request.
        return toSelectResponse(tx);
    }

    @Transactional(readOnly = true)
    public PaymentStatusResponse getStatus(String token) {
        PspTransaction tx = transactionRepository.findByPaymentToken(token)
                .orElseThrow(TransactionException::notFound);
        TransactionStatus status = tx.effectiveStatus(clock.instant());

        String redirectUrl = status.isFinal() ? returnUrlResolver.resolve(tx, status) : null;
        return new PaymentStatusResponse(status, status.isFinal(), redirectUrl);
    }

    private SelectMethodResponse toSelectResponse(PspTransaction tx) {
        return new SelectMethodResponse(tx.getStatus(), tx.getPaymentMethod(), null);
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