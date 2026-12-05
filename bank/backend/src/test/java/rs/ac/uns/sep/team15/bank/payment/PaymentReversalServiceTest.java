package rs.ac.uns.sep.team15.bank.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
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

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.auth.model.PspPrincipal;
import rs.ac.uns.sep.team15.bank.callback.model.CallbackOutbox;
import rs.ac.uns.sep.team15.bank.callback.repository.CallbackOutboxRepository;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.validation.CardInput;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures.Buyer;
import rs.ac.uns.sep.team15.bank.payment.dto.CardPaymentResult;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentResponse;
import rs.ac.uns.sep.team15.bank.payment.dto.PaymentStatusResponse;
import rs.ac.uns.sep.team15.bank.payment.dto.ReversalRequest;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;
import rs.ac.uns.sep.team15.bank.payment.service.CardPaymentService;
import rs.ac.uns.sep.team15.bank.payment.service.PaymentReversalService;
import rs.ac.uns.sep.team15.bank.payment.service.PaymentStatusService;

@SpringBootTest
@ActiveProfiles("test")
class PaymentReversalServiceTest {

    private static final String HOLDER = "Petar Petrovic";
    private static final String TIME = "2026-11-25T09:00:00Z";

    @Autowired
    PaymentReversalService reversal;
    @Autowired
    CardPaymentService cardPayments;
    @Autowired
    PaymentStatusService statusService;
    @Autowired PaymentFixtures fixtures;
    @Autowired BankTransactionRepository transactions;
    @Autowired AccountRepository accounts;
    @Autowired CallbackOutboxRepository outbox;
    @Autowired AuditEventRepository audit;

    private Merchant psp;
    private PspPrincipal principal;
    private String sellerTaxId;

    @BeforeEach
    void setUp() {
        psp = fixtures.psp();
        principal = fixtures.principal(psp);
        sellerTaxId = fixtures.legalEntity();
    }

    private InitPaymentResponse payment(String stan, String amount) {
        return fixtures.payment(psp, sellerTaxId, stan, amount);
    }

    private CardPaymentResult pay(InitPaymentResponse payment, Buyer buyer) {
        return cardPayments.pay(payment.paymentId(), new CardInput(buyer.card().pan(),
                buyer.card().expiryText(), buyer.card().cvv(), HOLDER));
    }

    private BankTransaction stored(InitPaymentResponse payment) {
        return transactions.findByPaymentId(payment.paymentId()).orElseThrow();
    }

    private String globalId(InitPaymentResponse payment) {
        return stored(payment).getGlobalTransactionId();
    }

    private Account account(Buyer buyer) {
        return accounts.findById(buyer.accountId()).orElseThrow();
    }

    private InitPaymentResponse reserved(Buyer buyer, String amount) {
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), amount);
        assertEquals(CardPaymentResult.SUCCESS, pay(payment, buyer).outcome());
        return payment;
    }

    @Test
    void reversingAReservedPaymentReleasesExactlyTheReservedAmount() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = reserved(buyer, "250.00");
        String gid = globalId(payment);

        PaymentStatusResponse response = reversal.reverse(principal, gid, new ReversalRequest("SESSION_NOT_ACTIVATED"));

        assertEquals("REVERSED", response.status());
        assertEquals(gid, response.globalTransactionId());
        assertNotNull(response.acquirerTimestamp());
        assertNull(response.failureReason());
        assertEquals(BankTransactionStatus.REVERSED, stored(payment).getStatus());
        Account account = account(buyer);
        assertEquals(0, new BigDecimal("1000.00").compareTo(account.getBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(account.getReservedBalance()));
    }

    @Test
    void theReversalIsQueuedForTheCallbackAndAudited() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = reserved(buyer, "250.00");
        reversal.reverse(principal, globalId(payment), null);

        BankTransaction transaction = stored(payment);
        List<CallbackOutbox> events = outbox.findByTransactionIdOrderByCreatedAtAsc(transaction.getId());
        assertEquals(2, events.size());
        assertTrue(events.get(0).getPayload().contains("\"status\":\"RESERVED\""));
        assertTrue(events.get(1).getPayload().contains("\"status\":\"REVERSED\""));
        assertTrue(events.get(1).getPayload().contains("\"globalTransactionId\":\"" + transaction.getGlobalTransactionId() + "\""));

        var reversed = audit.findByResourceIdOrderByCreatedAtAsc(transaction.getId().toString()).stream()
                .filter(e -> e.getAction() == AuditAction.PAYMENT_REVERSED).toList();
        assertEquals(1, reversed.size());
        assertEquals("merchant:" + psp.getPspMerchantId(), reversed.get(0).getActorId());
    }

    @Test
    void aRepeatedReversalChangesNothing() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = reserved(buyer, "250.00");
        String gid = globalId(payment);

        PaymentStatusResponse first = reversal.reverse(principal, gid, null);
        PaymentStatusResponse second = reversal.reverse(principal, gid, null);

        assertEquals(first, second);
        assertEquals(0, BigDecimal.ZERO.compareTo(account(buyer).getReservedBalance()));
        assertEquals(2, outbox.findByTransactionIdOrderByCreatedAtAsc(stored(payment).getId()).size());
        long audited = audit.findByResourceIdOrderByCreatedAtAsc(stored(payment).getId().toString()).stream()
                .filter(e -> e.getAction() == AuditAction.PAYMENT_REVERSED).count();
        assertEquals(1, audited);
    }

    @Test
    void theStatusQueryShowsTheReversal() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment("REV-" + PaymentFixtures.stan(), "100.00");
        pay(payment, buyer);
        reversal.reverse(principal, globalId(payment), null);

        BankTransaction transaction = stored(payment);
        PaymentStatusResponse status = statusService.status(principal, psp.getPspMerchantId(),
                transaction.getStan(), TIME);
        assertEquals("REVERSED", status.status());
    }

    @Test
    void releasedFundsCanBeUsedByAnotherPayment() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse first = reserved(buyer, "800.00");

        InitPaymentResponse second = payment(PaymentFixtures.stan(), "800.00");
        assertEquals(CardPaymentResult.INSUFFICIENT_FUNDS, pay(second, buyer).reason());

        reversal.reverse(principal, globalId(first), null);

        InitPaymentResponse third = payment(PaymentFixtures.stan(), "800.00");
        assertEquals(CardPaymentResult.SUCCESS, pay(third, buyer).outcome());
        assertEquals(0, new BigDecimal("800.00").compareTo(account(buyer).getReservedBalance()));
    }

    @Test
    void unknownAndForeignTransactionsAreNotFound() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = reserved(buyer, "100.00");
        String gid = globalId(payment);
        Merchant other = fixtures.psp();

        assertThrows(NotFoundException.class, () -> reversal.reverse(principal, "does-not-exist", null));
        assertThrows(NotFoundException.class, () -> reversal.reverse(principal, "x".repeat(100), null));
        assertThrows(NotFoundException.class, () -> reversal.reverse(fixtures.principal(other), gid, null));
        assertEquals(BankTransactionStatus.RESERVED, stored(payment).getStatus());
    }

    @Test
    void aPaymentThatWasNeverReservedHasNoGlobalIdAndIsNotFound() {
        InitPaymentResponse open = payment(PaymentFixtures.stan(), "100.00");
        assertNull(stored(open).getGlobalTransactionId());
        assertThrows(NotFoundException.class, () -> reversal.reverse(principal, "anything", null));
    }

    @Test
    void aTransactionThatIsNotReservedIsNotReversedEvenIfItHasAGlobalId() {
        InitPaymentResponse open = payment(PaymentFixtures.stan(), "100.00");
        BankTransaction transaction = stored(open);
        transaction.setGlobalTransactionId("gtx-forced");
        transaction.setAcquirerTimestamp(Instant.now());
        transactions.saveAndFlush(transaction);

        assertThrows(ConflictException.class, () -> reversal.reverse(principal, "gtx-forced", null));
        assertEquals(BankTransactionStatus.CREATED, stored(open).getStatus());
    }

    @Test
    void theReasonIsValidated() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = reserved(buyer, "100.00");
        String gid = globalId(payment);

        assertThrows(BadRequestException.class, () -> reversal.reverse(principal, gid, new ReversalRequest("<script>")));
        assertThrows(BadRequestException.class,
                () -> reversal.reverse(principal, gid, new ReversalRequest("a".repeat(65))));
        assertEquals(BankTransactionStatus.RESERVED, stored(payment).getStatus());

        assertEquals("REVERSED", reversal.reverse(principal, gid, new ReversalRequest("Session not started")).status());
    }

    @Test
    void parallelReversalsReleaseTheFundsOnlyOnce() throws Exception {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse first = reserved(buyer, "100.00");
        reserved(buyer, "150.00");
        String gid = globalId(first);

        int threads = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<PaymentStatusResponse>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(executor.submit(() -> {
                go.await();
                return reversal.reverse(principal, gid, null);
            }));
        }
        go.countDown();
        for (Future<PaymentStatusResponse> future : futures) {
            assertEquals("REVERSED", future.get().status());
        }
        executor.shutdown();

        assertEquals(0, new BigDecimal("150.00").compareTo(account(buyer).getReservedBalance()));
        assertEquals(2, outbox.findByTransactionIdOrderByCreatedAtAsc(stored(first).getId()).size());
    }
}