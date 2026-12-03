package rs.ac.uns.sep.team15.bank.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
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
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.validation.CardInput;
import rs.ac.uns.sep.team15.bank.common.exception.GoneException;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.bank.common.exception.ValidationFailedException;
import rs.ac.uns.sep.team15.bank.issuing.service.IssuedCard;
import rs.ac.uns.sep.team15.bank.issuing.generator.PanGenerator;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures.Buyer;
import rs.ac.uns.sep.team15.bank.payment.dto.CardPaymentResult;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentResponse;
import rs.ac.uns.sep.team15.bank.payment.dto.PaymentFormView;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.model.FailureReason;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;
import rs.ac.uns.sep.team15.bank.payment.service.CardPaymentService;

@SpringBootTest
@ActiveProfiles("test")
class CardPaymentServiceTest {

    private static final String HOLDER = "Petar Petrovic";

    @Autowired
    CardPaymentService service;
    @Autowired PaymentFixtures fixtures;
    @Autowired
    BankTransactionRepository transactions;
    @Autowired AccountRepository accounts;
    @Autowired AuditEventRepository audit;

    private Merchant psp;
    private String sellerTaxId;

    @BeforeEach
    void setUp() {
        psp = fixtures.psp();
        sellerTaxId = fixtures.legalEntity();
    }

    private InitPaymentResponse payment(String stan, String amount) {
        return fixtures.payment(psp, sellerTaxId, stan, amount);
    }

    private static CardInput input(IssuedCard card, String holder) {
        return new CardInput(card.pan(), card.expiryText(), card.cvv(), holder);
    }

    private BankTransaction stored(String paymentId) {
        return transactions.findByPaymentId(paymentId).orElseThrow();
    }

    private Account account(Buyer buyer) {
        return accounts.findById(buyer.accountId()).orElseThrow();
    }

    @Test
    void successfulPaymentReservesFundsAndMovesNoMoney() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        String stan = PaymentFixtures.stan();
        InitPaymentResponse payment = payment(stan, "250.00");

        CardPaymentResult result = service.pay(payment.paymentId(), input(buyer.card(), HOLDER));

        assertEquals(CardPaymentResult.SUCCESS, result.outcome());
        assertNull(result.reason());
        assertEquals(PaymentFixtures.RETURN_URL + "?stan=" + stan, result.redirectUrl());

        BankTransaction transaction = stored(payment.paymentId());
        assertEquals(BankTransactionStatus.RESERVED, transaction.getStatus());
        assertTrue(transaction.isUsed());
        assertNotNull(transaction.getGlobalTransactionId());
        assertNotNull(transaction.getAcquirerTimestamp());
        assertNull(transaction.getFailureReason());
        assertEquals(buyer.accountId(), transaction.getPayerAccount().getId());

        Account account = account(buyer);
        assertEquals(0, new BigDecimal("1000.00").compareTo(account.getBalance()));
        assertEquals(0, new BigDecimal("250.00").compareTo(account.getReservedBalance()));

        var events = audit.findByResourceIdOrderByCreatedAtAsc(transaction.getId().toString());
        assertTrue(events.stream().anyMatch(e -> e.getAction() == AuditAction.CARD_SUBMITTED));
        assertTrue(events.stream().anyMatch(e -> e.getAction() == AuditAction.FUNDS_RESERVED));
    }

    @Test
    void insufficientFundsFailsWithoutReserving() {
        Buyer buyer = fixtures.buyer("100.00", HOLDER, CardBrand.MASTERCARD);
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "250.00");

        CardPaymentResult result = service.pay(payment.paymentId(), input(buyer.card(), HOLDER));

        assertEquals(CardPaymentResult.FAILED, result.outcome());
        assertEquals(CardPaymentResult.INSUFFICIENT_FUNDS, result.reason());
        assertEquals(FailureReason.INSUFFICIENT_FUNDS, stored(payment.paymentId()).getFailureReason());
        assertEquals(0, BigDecimal.ZERO.compareTo(account(buyer).getReservedBalance()));
    }

    @Test
    void exactBalanceCanBeReserved() {
        Buyer buyer = fixtures.buyer("250.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "250.00");
        assertEquals(CardPaymentResult.SUCCESS,
                service.pay(payment.paymentId(), input(buyer.card(), HOLDER)).outcome());
    }

    @Test
    void wrongSecurityCodeFailsAsCardData() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "10.00");
        String wrong = String.format("%03d", (Integer.parseInt(buyer.card().cvv()) + 1) % 1000);

        CardPaymentResult result = service.pay(payment.paymentId(),
                new CardInput(buyer.card().pan(), buyer.card().expiryText(), wrong, HOLDER));

        assertEquals(CardPaymentResult.CARD_DATA, result.reason());
        assertEquals(FailureReason.INVALID_CVV, stored(payment.paymentId()).getFailureReason());
        assertEquals(0, BigDecimal.ZERO.compareTo(account(buyer).getReservedBalance()));
    }

    @Test
    void unknownCardFailsAsCardData() {
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "10.00");
        String unknownPan = new PanGenerator().generate(CardBrand.VISA);

        CardPaymentResult result = service.pay(payment.paymentId(),
                new CardInput(unknownPan, "12/30", "123", HOLDER));

        assertEquals(CardPaymentResult.CARD_DATA, result.reason());
        assertEquals(FailureReason.INVALID_CARD, stored(payment.paymentId()).getFailureReason());
    }

    @Test
    void wrongExpiryFailsAsCardData() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "10.00");
        int year = buyer.card().expiry().getYear() % 100;
        String otherExpiry = String.format("%02d/%02d", buyer.card().expiry().getMonthValue(), year - 1);

        CardPaymentResult result = service.pay(payment.paymentId(),
                new CardInput(buyer.card().pan(), otherExpiry, buyer.card().cvv(), HOLDER));

        assertEquals(CardPaymentResult.CARD_DATA, result.reason());
        assertEquals(FailureReason.INVALID_CARD, stored(payment.paymentId()).getFailureReason());
    }

    @Test
    void wrongHolderNameFailsAsCardData() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "10.00");

        CardPaymentResult result = service.pay(payment.paymentId(), input(buyer.card(), "Marko Markovic"));

        assertEquals(CardPaymentResult.CARD_DATA, result.reason());
        assertEquals(FailureReason.HOLDER_NAME_MISMATCH, stored(payment.paymentId()).getFailureReason());
    }

    @Test
    void holderNameMatchesRegardlessOfCaseAndDiacritics() {
        Buyer buyer = fixtures.buyer("1000.00", "Petar Petrović", CardBrand.VISA);
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "10.00");
        assertEquals(CardPaymentResult.SUCCESS,
                service.pay(payment.paymentId(), input(buyer.card(), "petar petrovic")).outcome());
    }

    @Test
    void thereIsOnlyOneAttemptPerForm() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "10.00");
        String wrong = String.format("%03d", (Integer.parseInt(buyer.card().cvv()) + 1) % 1000);

        service.pay(payment.paymentId(), new CardInput(buyer.card().pan(), buyer.card().expiryText(), wrong, HOLDER));

        assertThrows(GoneException.class, () -> service.pay(payment.paymentId(), input(buyer.card(), HOLDER)));
        assertEquals(BankTransactionStatus.FAILED, stored(payment.paymentId()).getStatus());
        assertEquals(0, BigDecimal.ZERO.compareTo(account(buyer).getReservedBalance()));
    }

    @Test
    void shapeErrorsDoNotConsumeTheAttempt() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "10.00");

        ValidationFailedException exception = assertThrows(ValidationFailedException.class, () ->
                service.pay(payment.paymentId(),
                        new CardInput("4111111111111112", buyer.card().expiryText(), "123", HOLDER)));
        assertTrue(exception.getErrors().containsKey("pan"));
        assertFalse(stored(payment.paymentId()).isUsed());

        assertEquals(CardPaymentResult.SUCCESS,
                service.pay(payment.paymentId(), input(buyer.card(), HOLDER)).outcome());
    }

    @Test
    void expiredFormIsGone() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "10.00");
        BankTransaction transaction = stored(payment.paymentId());
        transaction.setExpiresAt(Instant.now().minusSeconds(5));
        transactions.saveAndFlush(transaction);

        assertThrows(GoneException.class, () -> service.pay(payment.paymentId(), input(buyer.card(), HOLDER)));
        assertThrows(GoneException.class, () -> service.describe(payment.paymentId()));
        assertEquals(0, BigDecimal.ZERO.compareTo(account(buyer).getReservedBalance()));
    }

    @Test
    void unknownFormIsNotFound() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        assertThrows(NotFoundException.class, () -> service.pay("does-not-exist", input(buyer.card(), HOLDER)));
        assertThrows(NotFoundException.class, () -> service.describe("does-not-exist"));
        assertThrows(NotFoundException.class, () -> service.describe("x".repeat(100)));
    }

    @Test
    void formDetailsShowTheSellerAndTheLockedAmounts() {
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "250.00");
        PaymentFormView view = service.describe(payment.paymentId());

        assertEquals(PaymentFixtures.SELLER_NAME, view.sellerName());
        assertEquals("250.00", view.amount());
        assertEquals("RSD", view.currency());
        assertEquals("250.00", view.amountRsd());
        assertEquals(payment.expiresAt(), view.expiresAt());
        assertEquals(List.of("VISA", "MASTERCARD", "DINACARD"), view.acceptedBrands());
        assertFalse(stored(payment.paymentId()).isUsed());
    }

    @Test
    void parallelAttemptsOnTheSameFormReserveOnlyOnce() throws Exception {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "250.00");

        int threads = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<CardPaymentResult>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(executor.submit(() -> {
                start.await();
                return service.pay(payment.paymentId(), input(buyer.card(), HOLDER));
            }));
        }
        start.countDown();

        int succeeded = 0;
        int gone = 0;
        for (Future<CardPaymentResult> future : futures) {
            try {
                assertEquals(CardPaymentResult.SUCCESS, future.get().outcome());
                succeeded++;
            } catch (ExecutionException e) {
                assertTrue(e.getCause() instanceof GoneException, String.valueOf(e.getCause()));
                gone++;
            }
        }
        executor.shutdown();

        assertEquals(1, succeeded);
        assertEquals(threads - 1, gone);
        assertEquals(0, new BigDecimal("250.00").compareTo(account(buyer).getReservedBalance()));
    }

    @Test
    void concurrentPaymentsFromOneAccountNeverReserveMoreThanTheBalance() throws Exception {
        Buyer buyer = fixtures.buyer("100.00", HOLDER, CardBrand.VISA);
        int attempts = 5;
        List<String> paymentIds = new ArrayList<>();
        for (int i = 0; i < attempts; i++) {
            paymentIds.add(payment(PaymentFixtures.stan(), "30.00").paymentId());
        }

        ExecutorService executor = Executors.newFixedThreadPool(attempts);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<CardPaymentResult>> futures = new ArrayList<>();
        for (String paymentId : paymentIds) {
            futures.add(executor.submit(() -> {
                start.await();
                return service.pay(paymentId, input(buyer.card(), HOLDER));
            }));
        }
        start.countDown();

        long reserved = 0;
        for (Future<CardPaymentResult> future : futures) {
            try {
                if (CardPaymentResult.SUCCESS.equals(future.get().outcome())) {
                    reserved++;
                }
            } catch (ExecutionException e) {
            }
        }
        executor.shutdown();

        Account account = account(buyer);
        assertTrue(account.getReservedBalance().compareTo(account.getBalance()) <= 0);
        assertEquals(0, BigDecimal.valueOf(30).multiply(BigDecimal.valueOf(reserved))
                .compareTo(account.getReservedBalance()));
        assertTrue(reserved >= 1 && reserved <= 3, "reserved payments: " + reserved);
    }
}