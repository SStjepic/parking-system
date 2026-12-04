package rs.ac.uns.sep.team15.bank.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.callback.repository.CallbackOutboxRepository;
import rs.ac.uns.sep.team15.bank.callback.service.CallbackOutboxService;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.validation.CardInput;
import rs.ac.uns.sep.team15.bank.common.exception.GoneException;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures.Buyer;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentResponse;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.model.FailureReason;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;
import rs.ac.uns.sep.team15.bank.payment.service.CardPaymentService;
import rs.ac.uns.sep.team15.bank.payment.service.PaymentExpiryService;

@SpringBootTest
@ActiveProfiles("test")
class PaymentExpiryServiceTest {

    private static final String HOLDER = "Petar Petrovic";

    @Autowired PaymentFixtures fixtures;
    @Autowired
    BankTransactionRepository transactions;
    @Autowired AuditEventRepository audit;
    @Autowired AuditService auditService;
    @Autowired
    CardPaymentService cardPayments;
    @Autowired PlatformTransactionManager transactionManager;

    @Autowired
    CallbackOutboxService callbacks;
    @Autowired
    CallbackOutboxRepository outbox;

    private Merchant psp;
    private String sellerTaxId;
    private Instant start;

    @BeforeEach
    void setUp() {
        psp = fixtures.psp();
        sellerTaxId = fixtures.legalEntity();
        start = Instant.now();
    }

    /** The job as it would run at the given moment. Forms live 10 minutes, abandoned attempts are closed after 5. */
    private PaymentExpiryService jobAt(Instant now) {
        return new PaymentExpiryService(transactions, auditService, callbacks, Clock.fixed(now, ZoneOffset.UTC),
                transactionManager, 5, 1000);
    }

    private InitPaymentResponse payment() {
        return fixtures.payment(psp, sellerTaxId, PaymentFixtures.stan(), "100.00");
    }

    private BankTransaction stored(String paymentId) {
        return transactions.findByPaymentId(paymentId).orElseThrow();
    }

    private long events(BankTransaction transaction, AuditAction action) {
        return audit.findByResourceIdOrderByCreatedAtAsc(transaction.getId().toString()).stream()
                .filter(e -> e.getAction() == action).count();
    }

    @Test
    void unusedFormsPastTheirExpiryAreExpired() {
        InitPaymentResponse payment = payment();

        PaymentExpiryService.Result result = jobAt(start.plus(Duration.ofMinutes(11))).run();

        assertTrue(result.expired() >= 1);
        BankTransaction transaction = stored(payment.paymentId());
        assertEquals(BankTransactionStatus.EXPIRED, transaction.getStatus());
        assertEquals(FailureReason.FORM_EXPIRED, transaction.getFailureReason());
        assertFalse(transaction.isUsed());
        assertEquals(1, events(transaction, AuditAction.PAYMENT_EXPIRED));
    }

    @Test
    void formsThatAreStillOpenAreLeftAlone() {
        InitPaymentResponse payment = payment();
        jobAt(start.plus(Duration.ofMinutes(1))).run();
        assertEquals(BankTransactionStatus.CREATED, stored(payment.paymentId()).getStatus());
    }

    @Test
    void anExpiredFormCanNoLongerBePaid() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment();
        jobAt(start.plus(Duration.ofMinutes(11))).run();

        assertThrows(GoneException.class, () -> cardPayments.pay(payment.paymentId(),
                new CardInput(buyer.card().pan(), buyer.card().expiryText(), buyer.card().cvv(), HOLDER)));
    }

    @Test
    void reservedPaymentsAreNeverTouched() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment();
        cardPayments.pay(payment.paymentId(), new CardInput(buyer.card().pan(), buyer.card().expiryText(),
                buyer.card().cvv(), HOLDER));

        jobAt(start.plus(Duration.ofMinutes(30))).run();

        assertEquals(BankTransactionStatus.RESERVED, stored(payment.paymentId()).getStatus());
    }

    @Test
    void anAttemptThatWasTakenButNeverFinishedIsFailedAfterTheGracePeriod() {
        InitPaymentResponse payment = payment();
        BankTransaction transaction = stored(payment.paymentId());
        Integer claimed = new TransactionTemplate(transactionManager).execute(status ->
                transactions.claimAttempt(transaction.getId(), Instant.now(), BankTransactionStatus.CREATED));
        assertEquals(1, claimed);

        jobAt(start.plus(Duration.ofMinutes(1))).run();
        assertEquals(BankTransactionStatus.CREATED, stored(payment.paymentId()).getStatus());

        PaymentExpiryService.Result result = jobAt(start.plus(Duration.ofMinutes(6))).run();

        assertTrue(result.abandoned() >= 1);
        BankTransaction closed = stored(payment.paymentId());
        assertEquals(BankTransactionStatus.FAILED, closed.getStatus());
        assertEquals(FailureReason.INTERNAL_ERROR, closed.getFailureReason());
        assertTrue(closed.isUsed());
        assertEquals(1, events(closed, AuditAction.PAYMENT_FAILED));
    }

    @Test
    void runningTheJobAgainChangesNothing() {
        InitPaymentResponse payment = payment();
        PaymentExpiryService job = jobAt(start.plus(Duration.ofMinutes(11)));
        job.run();

        PaymentExpiryService.Result second = job.run();

        assertEquals(0, second.expired());
        assertEquals(0, second.abandoned());
        assertEquals(1, events(stored(payment.paymentId()), AuditAction.PAYMENT_EXPIRED));
    }

    @Test
    void parallelRunsExpireEveryFormExactlyOnce() throws Exception {
        List<InitPaymentResponse> payments = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            payments.add(payment());
        }

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<PaymentExpiryService.Result>> futures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            futures.add(executor.submit(() -> {
                go.await();
                return jobAt(start.plus(Duration.ofMinutes(11))).run();
            }));
        }
        go.countDown();
        for (Future<PaymentExpiryService.Result> future : futures) {
            future.get();
        }
        executor.shutdown();

        for (InitPaymentResponse payment : payments) {
            BankTransaction transaction = stored(payment.paymentId());
            assertEquals(BankTransactionStatus.EXPIRED, transaction.getStatus());
            assertEquals(1, events(transaction, AuditAction.PAYMENT_EXPIRED));
        }
    }

    @Test
    void anExpiredFormIsReportedToThePspExactlyOnce() {
        InitPaymentResponse payment = payment();
        PaymentExpiryService job = jobAt(start.plus(Duration.ofMinutes(11)));
        job.run();
        job.run();

        var events = outbox.findByTransactionIdOrderByCreatedAtAsc(stored(payment.paymentId()).getId());
        assertEquals(1, events.size());
        assertTrue(events.get(0).getPayload().contains("\"status\":\"EXPIRED\""));
        assertTrue(events.get(0).getPayload().contains("\"failureReason\":\"FORM_EXPIRED\""));
    }

    @Test
    void anAbandonedAttemptIsReportedAsFailed() {
        InitPaymentResponse payment = payment();
        BankTransaction transaction = stored(payment.paymentId());
        new TransactionTemplate(transactionManager).execute(status ->
                transactions.claimAttempt(transaction.getId(), Instant.now(), BankTransactionStatus.CREATED));

        jobAt(start.plus(Duration.ofMinutes(6))).run();

        var events = outbox.findByTransactionIdOrderByCreatedAtAsc(transaction.getId());
        assertEquals(1, events.size());
        assertTrue(events.get(0).getPayload().contains("\"status\":\"FAILED\""));
    }
}