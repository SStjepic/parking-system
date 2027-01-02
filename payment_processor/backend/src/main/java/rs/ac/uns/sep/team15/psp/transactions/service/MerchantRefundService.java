package rs.ac.uns.sep.team15.psp.transactions.service;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.bank.model.BankPayment;
import rs.ac.uns.sep.team15.psp.bank.model.BankPaymentStatus;
import rs.ac.uns.sep.team15.psp.bank.repository.BankPaymentRepository;
import rs.ac.uns.sep.team15.psp.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.transactions.dto.MerchantRefundResponse;
import rs.ac.uns.sep.team15.psp.transactions.model.MerchantRefundRequest;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.RefundRequestStatus;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.repository.MerchantRefundRequestRepository;
import rs.ac.uns.sep.team15.psp.transactions.repository.PspTransactionRepository;
import rs.ac.uns.sep.team15.psp.transactions.exception.TransactionException;
import rs.ac.uns.sep.team15.psp.webhook.service.MerchantWebhookOutbox;

@Service
@RequiredArgsConstructor
@Slf4j
public class MerchantRefundService {

    private static final int BATCH_SIZE = 20;

    private final PspTransactionRepository transactions;
    private final MerchantRefundRequestRepository refunds;
    private final BankPaymentRepository bankPayments;
    private final MerchantWebhookOutbox webhookOutbox;
    private final Clock clock;

    @Transactional
    public MerchantRefundResponse request(UUID merchantId, UUID merchantOrderId) {
        String orderId = merchantOrderId.toString();
        PspTransaction transaction = transactions.findByMerchantIdAndMerchantOrderIdForUpdate(merchantId, orderId)
                .orElseThrow(() -> new NotFoundException("Transaction not found"));
        MerchantRefundRequest existing = refunds.findByTransactionId(transaction.getId()).orElse(null);
        if (existing != null) {
            if (existing.getStatus() == RefundRequestStatus.FAILED) {
                throw TransactionException.invalidState();
            }
            return response(transaction, existing);
        }
        if (transaction.getStatus() != TransactionStatus.SUCCESS) {
            throw TransactionException.invalidState();
        }
        if (!PaymentMethodCode.CARD.equals(transaction.getPaymentMethod())
                && !PaymentMethodCode.QR.equals(transaction.getPaymentMethod())) {
            throw TransactionException.methodNotAvailable();
        }

        BankPayment payment = bankPayments.findByTransactionId(transaction.getId())
                .orElseThrow(TransactionException::invalidState);
        if (payment.getBankStatus() != BankPaymentStatus.RESERVED || isBlank(payment.getGlobalTransactionId())) {
            throw TransactionException.invalidState();
        }
        MerchantRefundRequest request = refunds.save(MerchantRefundRequest.create(transaction, clock.instant()));
        log.info("Refund request accepted for merchant order {}", orderId);
        return response(transaction, request);
    }

    @Transactional
    public List<RefundJob> claimBatch() {
        var now = clock.instant();
        List<UUID> ids = refunds.findDueIds(RefundRequestStatus.PENDING, now, PageRequest.of(0, BATCH_SIZE));
        if (ids.isEmpty()) {
            return List.of();
        }

        return refunds.lockDue(ids, RefundRequestStatus.PENDING, now).stream().map(request -> {
            request.lease(now, Duration.ofMinutes(1));
            PspTransaction transaction = request.getTransaction();
            BankPayment payment = bankPayments.findByTransactionId(transaction.getId())
                    .orElseThrow(() -> new IllegalStateException("Refund has no bank payment"));
            return new RefundJob(request.getId(), transaction.getId(), payment.getGlobalTransactionId(),
                    transaction.getAmount(), transaction.getCurrency());
        }).toList();
    }

    @Transactional
    public void retry(UUID refundRequestId, String error) {
        refunds.findById(refundRequestId).filter(request -> request.getStatus() == RefundRequestStatus.PENDING)
                .ifPresent(request -> {
                    var now = clock.instant();
                    Duration delay = Duration.ofSeconds(
                            10L * (1L << Math.min(request.getAttempts() - 1, 8)));
                    request.retry(now.plus(delay), error);
                });
    }

    @Transactional
    public void fail(UUID refundRequestId, String error) {
        refunds.findById(refundRequestId).filter(request -> request.getStatus() == RefundRequestStatus.PENDING)
                .ifPresent(request -> {
                    request.fail(error);
                    log.error("ALERT: refund request {} for transaction {} was rejected by the bank",
                            request.getId(), request.getTransaction().getId());
                });
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean bankReversed(PspTransaction transaction, String globalTransactionId) {
        return markReversed(transaction, globalTransactionId);
    }

    @Transactional
    public void confirmReversal(UUID transactionId, String globalTransactionId) {
        PspTransaction transaction = transactions.findByIdForUpdate(transactionId)
                .orElseThrow(() -> new IllegalStateException("Transaction missing for refund"));
        BankPayment payment = bankPayments.findByTransactionId(transactionId)
                .orElseThrow(() -> new IllegalStateException("Refund has no bank payment"));
        if (!globalTransactionId.equals(payment.getGlobalTransactionId())) {
            throw new IllegalStateException("Bank reversal reference differs from the stored payment");
        }
        var now = clock.instant();
        payment.applyCallback(BankPaymentStatus.REVERSED, globalTransactionId, null, null, now);
        markReversed(transaction, globalTransactionId);
    }

    private boolean markReversed(PspTransaction transaction, String globalTransactionId) {
        BankPayment payment = bankPayments.findByTransactionId(transaction.getId())
                .orElseThrow(() -> new IllegalStateException("Refund has no bank payment"));
        if (globalTransactionId == null || !globalTransactionId.equals(payment.getGlobalTransactionId())) {
            return false;
        }
        MerchantRefundRequest request = refunds.findByTransactionIdForUpdate(transaction.getId()).orElse(null);
        if (request == null) {
            return false;
        }
        if (request.markReversed(clock.instant())) {
            webhookOutbox.enqueueRefund(transaction, globalTransactionId, clock.instant());
        }
        return true;
    }

    private static MerchantRefundResponse response(PspTransaction transaction, MerchantRefundRequest request) {
        String status = request.getStatus() == RefundRequestStatus.REVERSED ? "REFUNDED" : "PENDING";
        return new MerchantRefundResponse(transaction.getMerchantOrderId(), status);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}