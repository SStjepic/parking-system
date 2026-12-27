package rs.ac.uns.sep.team15.bank.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.auth.model.PspPrincipal;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.validation.CardInput;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures.Buyer;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentResponse;
import rs.ac.uns.sep.team15.bank.payment.dto.PaymentStatusResponse;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;
import rs.ac.uns.sep.team15.bank.payment.service.CardPaymentService;
import rs.ac.uns.sep.team15.bank.payment.service.PaymentStatusService;

@SpringBootTest
@ActiveProfiles("test")
class PaymentStatusServiceTest {

    private static final String TIME = "2026-11-25T09:00:00Z";
    private static final String HOLDER = "Petar Petrovic";

    @Autowired
    PaymentStatusService statusService;
    @Autowired
    CardPaymentService cardPayments;
    @Autowired PaymentFixtures fixtures;
    @Autowired
    BankTransactionRepository transactions;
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

    private PaymentStatusResponse query(String stan) {
        return statusService.status(principal, psp.getPspMerchantId(), stan, TIME);
    }

    @Test
    void anOpenPaymentIsCreated() {
        String stan = PaymentFixtures.stan();
        fixtures.payment(psp, sellerTaxId, stan, "250.00");

        PaymentStatusResponse response = query(stan);

        assertEquals("CREATED", response.status());
        assertEquals(psp.getPspMerchantId(), response.merchantId());
        assertEquals(stan, response.stan());
        assertEquals(TIME, response.pspTimestamp());
        assertEquals("250.00", response.amount());
        assertEquals("250.00", response.amountRsd());
        assertEquals("RSD", response.currency());
        assertNull(response.globalTransactionId());
        assertNull(response.acquirerTimestamp());
        assertNull(response.failureReason());
    }

    @Test
    void aReservedPaymentCarriesTheGlobalIdAndTimestamp() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        String stan = PaymentFixtures.stan();
        InitPaymentResponse payment = fixtures.payment(psp, sellerTaxId, stan, "100.00");
        cardPayments.pay(payment.paymentId(), new CardInput(buyer.card().pan(), buyer.card().expiryText(),
                buyer.card().cvv(), HOLDER));

        PaymentStatusResponse response = query(stan);

        assertEquals("RESERVED", response.status());
        assertNotNull(response.globalTransactionId());
        assertNotNull(response.acquirerTimestamp());
        assertNull(response.failureReason());
    }

    @Test
    void aWrongSecurityCodeShowsAsCoarseCardData() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        String stan = PaymentFixtures.stan();
        InitPaymentResponse payment = fixtures.payment(psp, sellerTaxId, stan, "100.00");
        String wrong = String.format("%03d", (Integer.parseInt(buyer.card().cvv()) + 1) % 1000);
        cardPayments.pay(payment.paymentId(),
                new CardInput(buyer.card().pan(), buyer.card().expiryText(), wrong, HOLDER));

        PaymentStatusResponse response = query(stan);

        assertEquals("FAILED", response.status());
        assertEquals("INVALID_CARD_DATA", response.failureReason());
        assertNull(response.globalTransactionId());
    }

    @Test
    void insufficientFundsIsReportedAsSuch() {
        Buyer buyer = fixtures.buyer("5.00", HOLDER, CardBrand.VISA);
        String stan = PaymentFixtures.stan();
        InitPaymentResponse payment = fixtures.payment(psp, sellerTaxId, stan, "100.00");
        cardPayments.pay(payment.paymentId(), new CardInput(buyer.card().pan(), buyer.card().expiryText(),
                buyer.card().cvv(), HOLDER));

        assertEquals("INSUFFICIENT_FUNDS", query(stan).failureReason());
    }

    @Test
    void aLapsedFormIsReportedAsExpiredWithoutWritingAnything() {
        String stan = PaymentFixtures.stan();
        InitPaymentResponse payment = fixtures.payment(psp, sellerTaxId, stan, "100.00");
        BankTransaction transaction = transactions.findByPaymentId(payment.paymentId()).orElseThrow();
        transaction.setExpiresAt(Instant.now().minusSeconds(5));
        transactions.saveAndFlush(transaction);

        PaymentStatusResponse response = query(stan);

        assertEquals("EXPIRED", response.status());
        assertEquals("FORM_EXPIRED", response.failureReason());
        assertEquals("CREATED", response.persistedStatus());
        assertEquals(BankTransactionStatus.CREATED,
                transactions.findByPaymentId(payment.paymentId()).orElseThrow().getStatus());
    }

    @Test
    void unknownTransactionIsNotFound() {
        assertThrows(NotFoundException.class, () -> query("DOES-NOT-EXIST"));
    }

    @Test
    void anotherPspCannotSeeTheTransaction() {
        String stan = PaymentFixtures.stan();
        fixtures.payment(psp, sellerTaxId, stan, "100.00");
        Merchant other = fixtures.psp();

        assertThrows(NotFoundException.class,
                () -> statusService.status(fixtures.principal(other), other.getPspMerchantId(), stan, TIME));
        assertThrows(NotFoundException.class,
                () -> statusService.status(fixtures.principal(other), psp.getPspMerchantId(), stan, TIME));
    }

    @Test
    void malformedParametersAreRejected() {
        assertThrows(BadRequestException.class,
                () -> statusService.status(principal, psp.getPspMerchantId(), "bad stan!", TIME));
        assertThrows(BadRequestException.class,
                () -> statusService.status(principal, psp.getPspMerchantId(), "STAN-1", "yesterday"));
        assertThrows(BadRequestException.class,
                () -> statusService.status(principal, psp.getPspMerchantId(), "STAN-1", null));
        assertThrows(BadRequestException.class,
                () -> statusService.status(principal, psp.getPspMerchantId(), null, TIME));
    }

    @Test
    void everyQueryIsAudited() {
        String stan = PaymentFixtures.stan();
        fixtures.payment(psp, sellerTaxId, stan, "100.00");
        query(stan);
        query(stan);

        BankTransaction transaction = transactions
                .findByMerchantIdAndStanAndPspTimestamp(psp.getId(), stan, Instant.parse(TIME)).orElseThrow();
        long queries = audit.findByResourceIdOrderByCreatedAtAsc(transaction.getId().toString()).stream()
                .filter(e -> e.getAction() == AuditAction.PAYMENT_STATUS_QUERIED).count();
        assertEquals(2, queries);
        assertTrue(audit.findByResourceIdOrderByCreatedAtAsc(transaction.getId().toString()).stream()
                .anyMatch(e -> e.getActorId().equals("merchant:" + psp.getPspMerchantId())));
    }
}