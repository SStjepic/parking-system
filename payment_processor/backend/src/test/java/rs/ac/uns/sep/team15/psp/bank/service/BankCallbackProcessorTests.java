package rs.ac.uns.sep.team15.psp.bank.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import rs.ac.uns.sep.team15.psp.bank.dto.BankCallbackPayload;
import rs.ac.uns.sep.team15.psp.bank.dto.BankStatusSnapshot;
import rs.ac.uns.sep.team15.psp.bank.exception.BankCallbackException;
import rs.ac.uns.sep.team15.psp.bank.model.BankCallbackEvent;
import rs.ac.uns.sep.team15.psp.bank.model.BankPayment;
import rs.ac.uns.sep.team15.psp.bank.model.BankPaymentStatus;
import rs.ac.uns.sep.team15.psp.bank.model.CallbackOutcome;
import rs.ac.uns.sep.team15.psp.bank.repository.BankCallbackEventRepository;
import rs.ac.uns.sep.team15.psp.bank.repository.BankPaymentRepository;
import rs.ac.uns.sep.team15.psp.transactions.service.MerchantRefundService;
import rs.ac.uns.sep.team15.psp.transactions.service.PaymentOutcomeService;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.StatusChangeSource;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatusHistory;
import rs.ac.uns.sep.team15.psp.transactions.repository.PspTransactionRepository;
import rs.ac.uns.sep.team15.psp.transactions.repository.TransactionStatusHistoryRepository;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.webhook.service.MerchantWebhookOutbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BankCallbackProcessorTests {

    private static final UUID TRANSACTION_ID = UUID.randomUUID();
    private static final UUID MERCHANT_ID = UUID.randomUUID();
    private static final String STAN = "0123456789abcdef0123456789abcdef";
    private static final Instant PSP_TIMESTAMP = Instant.parse("2026-03-01T10:00:00Z");
    private static final Instant NOW = Instant.parse("2026-03-01T10:01:00Z");
    private static final Instant ACQUIRER_TIMESTAMP = Instant.parse("2026-03-01T10:00:45Z");
    private static final BigDecimal AMOUNT = new BigDecimal("25.00");

    @Test
    void appliesReservationOnceAndQueuesSuccessfulMerchantWebhook() {
        Fixture fixture = new Fixture(TransactionStatus.PENDING);

        fixture.processor.process(fixture.event("reserve-event", BankPaymentStatus.RESERVED));

        assertThat(fixture.transaction.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
        verify(fixture.payment).applyCallback(BankPaymentStatus.RESERVED, "bank-reference",
                ACQUIRER_TIMESTAMP, null, NOW);
        verify(fixture.outbox).enqueue(fixture.transaction, "bank-reference", ACQUIRER_TIMESTAMP);
        TransactionStatusHistory history = fixture.savedHistory();
        assertThat(history.getOldStatus()).isEqualTo(TransactionStatus.PENDING);
        assertThat(history.getNewStatus()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(history.getSource()).isEqualTo(StatusChangeSource.BANK_CALLBACK);
        assertThat(fixture.savedEvent().getOutcome()).isEqualTo(CallbackOutcome.APPLIED);
    }

    @Test
    void recordsLateReservationAsSuccessSoItCanBeRefunded() {
        Fixture fixture = new Fixture(TransactionStatus.FAILED);

        fixture.processor.process(fixture.event("late-reserve", BankPaymentStatus.RESERVED));

        assertThat(fixture.transaction.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(fixture.savedHistory().getOldStatus()).isEqualTo(TransactionStatus.FAILED);
        assertThat(fixture.savedHistory().getNewStatus()).isEqualTo(TransactionStatus.SUCCESS);
        verify(fixture.outbox).enqueue(fixture.transaction, "bank-reference", ACQUIRER_TIMESTAMP);
        assertThat(fixture.savedEvent().getOutcome()).isEqualTo(CallbackOutcome.APPLIED);
    }

    @Test
    void doesNotApplyCallbackWhoseAmountDoesNotMatchStoredTransaction() {
        Fixture fixture = new Fixture(TransactionStatus.PENDING);

        fixture.processor.process(new BankCallbackPayload("amount-mismatch", "merchant", STAN, PSP_TIMESTAMP,
                BankPaymentStatus.RESERVED, "bank-reference", ACQUIRER_TIMESTAMP,
                new BigDecimal("26.00"), "USD", null, null));

        assertThat(fixture.transaction.getStatus()).isEqualTo(TransactionStatus.PENDING);
        verify(fixture.payment, never()).applyCallback(any(), any(), any(), any(), any());
        verify(fixture.historyRepository, never()).save(any());
        verify(fixture.outbox, never()).enqueue(any(), any(), any());
        assertThat(fixture.savedEvent().getOutcome()).isEqualTo(CallbackOutcome.MISMATCH);
    }

    @Test
    void ignoresDuplicateEventIdWithoutApplyingItAgain() {
        Fixture fixture = new Fixture(TransactionStatus.PENDING);
        when(fixture.events.existsById("duplicate-event")).thenReturn(true);

        fixture.processor.process(fixture.event("duplicate-event", BankPaymentStatus.RESERVED));

        assertThat(fixture.transaction.getStatus()).isEqualTo(TransactionStatus.PENDING);
        verify(fixture.payment, never()).applyCallback(any(), any(), any(), any(), any());
        verify(fixture.events, never()).save(any());
        verify(fixture.outbox, never()).enqueue(any(), any(), any());
    }

    @Test
    void rejectsUnknownStan() {
        Fixture fixture = new Fixture(TransactionStatus.PENDING);
        when(fixture.payments.findByStan(STAN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> fixture.processor.process(fixture.event("unknown", BankPaymentStatus.FAILED)))
                .isInstanceOf(BankCallbackException.class)
                .satisfies(error -> assertThat(((BankCallbackException) error).getStatus())
                        .isEqualTo(org.springframework.http.HttpStatus.NOT_FOUND));

        verify(fixture.transactions, never()).findByIdForUpdate(any());
    }

    @Test
    void failedCallbackSettlesPendingTransactionAndQueuesWebhook() {
        Fixture fixture = new Fixture(TransactionStatus.PENDING);

        fixture.processor.process(fixture.event("failure-event", BankPaymentStatus.FAILED));

        assertThat(fixture.transaction.getStatus()).isEqualTo(TransactionStatus.FAILED);
        assertThat(fixture.savedHistory().getNewStatus()).isEqualTo(TransactionStatus.FAILED);
        verify(fixture.outbox).enqueue(fixture.transaction, null, NOW);
        assertThat(fixture.savedEvent().getOutcome()).isEqualTo(CallbackOutcome.APPLIED);
    }

    @Test
    void statusQueryAndLateCallbackShareOneTransitionAndOneNotification() {
        Fixture fixture = new Fixture(TransactionStatus.PENDING);
        when(fixture.payments.findByTransactionId(TRANSACTION_ID)).thenReturn(Optional.of(fixture.payment));
        var snapshot = new BankStatusSnapshot("merchant", STAN, PSP_TIMESTAMP,
                BankPaymentStatus.RESERVED, "bank-reference", ACQUIRER_TIMESTAMP, AMOUNT, "USD", null, null);

        fixture.processor.reconcile(snapshot);
        fixture.processor.process(fixture.event("reserve-event", BankPaymentStatus.RESERVED));
        fixture.processor.reconcile(snapshot);

        assertThat(fixture.transaction.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(fixture.savedHistory().getSource()).isEqualTo(StatusChangeSource.BANK_STATUS_QUERY);
        verify(fixture.outbox).enqueue(fixture.transaction, "bank-reference", ACQUIRER_TIMESTAMP);
        assertThat(fixture.savedEvent().getOutcome()).isEqualTo(CallbackOutcome.IGNORED);
    }

    @Test
    void onlyExpiresAnUnissuedFormAfterThePspDeadline() {
        Fixture fixture = new Fixture(TransactionStatus.PENDING);
        fixture.processor.expireUnissuedForm(TRANSACTION_ID);
        assertThat(fixture.transaction.getStatus()).isEqualTo(TransactionStatus.PENDING);

        ReflectionTestUtils.setField(fixture.transaction, "expiresAt", NOW);
        when(fixture.payments.findByTransactionId(TRANSACTION_ID)).thenReturn(Optional.of(fixture.payment));
        when(fixture.payment.hasPaymentForm()).thenReturn(true, false);
        fixture.processor.expireUnissuedForm(TRANSACTION_ID);
        assertThat(fixture.transaction.getStatus()).isEqualTo(TransactionStatus.PENDING);

        fixture.processor.expireUnissuedForm(TRANSACTION_ID);
        assertThat(fixture.transaction.getStatus()).isEqualTo(TransactionStatus.EXPIRED);
        verify(fixture.outbox).enqueue(fixture.transaction, null, NOW);
    }

    @Test
    void reversalCallbackCompletesRefundAndDoesNotChangePaymentStatus() {
        Fixture fixture = new Fixture(TransactionStatus.SUCCESS);
        when(fixture.payment.getGlobalTransactionId()).thenReturn("bank-reference");
        when(fixture.refunds.bankReversed(fixture.transaction, "bank-reference")).thenReturn(true);

        fixture.processor.process(fixture.event("reverse-event", BankPaymentStatus.REVERSED));

        assertThat(fixture.transaction.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
        verify(fixture.payment).applyCallback(BankPaymentStatus.REVERSED, "bank-reference",
                ACQUIRER_TIMESTAMP, null, NOW);
        verify(fixture.refunds).bankReversed(fixture.transaction, "bank-reference");
        verify(fixture.outbox, never()).enqueue(any(), any(), any());
        assertThat(fixture.savedEvent().getOutcome()).isEqualTo(CallbackOutcome.APPLIED);
    }

    private static final class Fixture {
        private final BankPaymentRepository payments = mock(BankPaymentRepository.class);
        private final BankCallbackEventRepository events = mock(BankCallbackEventRepository.class);
        private final PspTransactionRepository transactions = mock(PspTransactionRepository.class);
        private final TransactionStatusHistoryRepository historyRepository =
                mock(TransactionStatusHistoryRepository.class);
        private final MerchantWebhookOutbox outbox = mock(MerchantWebhookOutbox.class);
        private final MerchantRefundService refunds = mock(MerchantRefundService.class);
        private final BankPayment payment = mock(BankPayment.class);
        private final PspTransaction transaction = PspTransaction.create(MERCHANT_ID, "order-1", AMOUNT,
                "USD", PSP_TIMESTAMP, "payment-token", NOW.plusSeconds(600), NOW);
        private final PaymentOutcomeService outcomes = new PaymentOutcomeService(historyRepository, outbox);
        private final BankCallbackProcessor processor = new BankCallbackProcessor(payments, events, transactions,
                outcomes, refunds, Clock.fixed(NOW, ZoneOffset.UTC));

        private Fixture(TransactionStatus initialStatus) {
            ReflectionTestUtils.setField(transaction, "id", TRANSACTION_ID);
            transaction.selectMethod(PaymentMethodCode.CARD, NOW.minusSeconds(30));
            if (initialStatus == TransactionStatus.FAILED) {
                transaction.changeStatus(TransactionStatus.FAILED, NOW.minusSeconds(10));
            } else if (initialStatus == TransactionStatus.SUCCESS) {
                transaction.changeStatus(TransactionStatus.SUCCESS, NOW.minusSeconds(10));
            }
            when(payments.findByStan(STAN)).thenReturn(Optional.of(payment));
            when(payment.getTransactionId()).thenReturn(TRANSACTION_ID);
            when(payment.getPspTimestamp()).thenReturn(PSP_TIMESTAMP);
            when(transactions.findByIdForUpdate(TRANSACTION_ID)).thenReturn(Optional.of(transaction));
            when(events.existsById("reserve-event")).thenReturn(false);
            when(events.existsById("late-reserve")).thenReturn(false);
            when(events.existsById("amount-mismatch")).thenReturn(false);
            when(events.existsById("duplicate-event")).thenReturn(false);
            when(events.existsById("unknown")).thenReturn(false);
            when(events.existsById("failure-event")).thenReturn(false);
            when(events.existsById("reverse-event")).thenReturn(false);
        }

        private BankCallbackPayload event(String eventId, BankPaymentStatus status) {
            return new BankCallbackPayload(eventId, "merchant", STAN, PSP_TIMESTAMP, status, "bank-reference",
                    ACQUIRER_TIMESTAMP, AMOUNT, "USD", null, null);
        }

        private TransactionStatusHistory savedHistory() {
            org.mockito.ArgumentCaptor<TransactionStatusHistory> captor =
                    org.mockito.ArgumentCaptor.forClass(TransactionStatusHistory.class);
            verify(historyRepository).save(captor.capture());
            return captor.getValue();
        }

        private BankCallbackEvent savedEvent() {
            org.mockito.ArgumentCaptor<BankCallbackEvent> captor =
                    org.mockito.ArgumentCaptor.forClass(BankCallbackEvent.class);
            verify(events).save(captor.capture());
            return captor.getValue();
        }
    }
}