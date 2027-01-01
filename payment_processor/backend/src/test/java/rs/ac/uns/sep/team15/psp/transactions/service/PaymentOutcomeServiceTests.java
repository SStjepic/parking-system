package rs.ac.uns.sep.team15.psp.transactions.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.StatusChangeSource;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatusHistory;
import rs.ac.uns.sep.team15.psp.transactions.repository.TransactionStatusHistoryRepository;
import rs.ac.uns.sep.team15.psp.webhook.service.MerchantWebhookOutbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class PaymentOutcomeServiceTests {

    private static final UUID TRANSACTION_ID = UUID.randomUUID();
    private static final UUID MERCHANT_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2027-01-01T12:00:00Z");

    private final TransactionStatusHistoryRepository historyRepository =
            mock(TransactionStatusHistoryRepository.class);
    private final MerchantWebhookOutbox webhookOutbox = mock(MerchantWebhookOutbox.class);
    private final PaymentOutcomeService service = new PaymentOutcomeService(historyRepository, webhookOutbox);

    @Test
    void confirmsSuccessAndRecordsHistoryAndMerchantNotification() {
        PspTransaction transaction = transaction(TransactionStatus.PENDING);
        Instant occurredAt = NOW.minusSeconds(10);

        boolean applied = service.confirmSuccess(transaction, "provider-reference", occurredAt, NOW,
                StatusChangeSource.BANK_CALLBACK);

        assertThat(applied).isTrue();
        assertThat(transaction.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
        TransactionStatusHistory change = savedHistory();
        assertThat(change.getOldStatus()).isEqualTo(TransactionStatus.PENDING);
        assertThat(change.getNewStatus()).isEqualTo(TransactionStatus.SUCCESS);
        verify(webhookOutbox).enqueue(transaction, "provider-reference", occurredAt);
    }

    @Test
    void confirmsLateSuccessAfterAnEarlierFailure() {
        PspTransaction transaction = transaction(TransactionStatus.FAILED);

        boolean applied = service.confirmSuccess(transaction, null, NOW, NOW, StatusChangeSource.BANK_CALLBACK);

        assertThat(applied).isTrue();
        assertThat(transaction.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(savedHistory().getOldStatus()).isEqualTo(TransactionStatus.FAILED);
        verify(webhookOutbox).enqueue(transaction, null, NOW);
    }

    @Test
    void settlesPendingPaymentsButIgnoresAlreadyFinalPayments() {
        PspTransaction pending = transaction(TransactionStatus.PENDING);
        PspTransaction failed = transaction(TransactionStatus.FAILED);

        assertThat(service.settle(pending, TransactionStatus.EXPIRED, NOW, StatusChangeSource.BANK_STATUS_QUERY))
                .isTrue();
        assertThat(pending.getStatus()).isEqualTo(TransactionStatus.EXPIRED);
        verify(webhookOutbox).enqueue(pending, null, NOW);

        assertThat(service.settle(failed, TransactionStatus.FAILED, NOW, StatusChangeSource.BANK_STATUS_QUERY))
                .isFalse();
        verify(webhookOutbox, never()).enqueue(failed, null, NOW);
    }

    @Test
    void rejectsSuccessAsASettlementStatus() {
        PspTransaction transaction = transaction(TransactionStatus.PENDING);

        assertThatThrownBy(() -> service.settle(transaction, TransactionStatus.SUCCESS, NOW,
                StatusChangeSource.BANK_STATUS_QUERY))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(transaction.getStatus()).isEqualTo(TransactionStatus.PENDING);
        verify(historyRepository, never()).save(any());
        verify(webhookOutbox, never()).enqueue(any(), any(), any());
    }

    private static PspTransaction transaction(TransactionStatus status) {
        PspTransaction transaction = PspTransaction.create(MERCHANT_ID, "order-" + UUID.randomUUID(),
                new BigDecimal("10.00"), "RSD", NOW, UUID.randomUUID().toString(), NOW.plusSeconds(60), NOW);
        ReflectionTestUtils.setField(transaction, "id", TRANSACTION_ID);
        transaction.selectMethod(PaymentMethodCode.CARD, NOW);
        if (status != TransactionStatus.PENDING) {
            transaction.changeStatus(status, NOW);
        }
        return transaction;
    }

    private TransactionStatusHistory savedHistory() {
        org.mockito.ArgumentCaptor<TransactionStatusHistory> captor =
                org.mockito.ArgumentCaptor.forClass(TransactionStatusHistory.class);
        verify(historyRepository).save(captor.capture());
        return captor.getValue();
    }
}
