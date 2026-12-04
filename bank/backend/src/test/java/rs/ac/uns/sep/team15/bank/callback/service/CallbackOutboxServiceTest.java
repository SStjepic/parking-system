package rs.ac.uns.sep.team15.bank.callback.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.callback.model.CallbackOutbox;
import rs.ac.uns.sep.team15.bank.callback.model.OutboxStatus;
import rs.ac.uns.sep.team15.bank.callback.repository.CallbackOutboxRepository;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.validation.CardInput;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures.Buyer;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentResponse;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;
import rs.ac.uns.sep.team15.bank.payment.service.CardPaymentService;

@SpringBootTest
@ActiveProfiles("test")
class CallbackOutboxServiceTest {

    private static final String HOLDER = "Petar Petrovic";

    @Autowired CallbackOutboxService service;
    @Autowired CallbackOutboxRepository outbox;
    @Autowired CardPaymentService cardPayments;
    @Autowired BankTransactionRepository transactions;
    @Autowired PaymentFixtures fixtures;
    @Autowired PlatformTransactionManager transactionManager;

    private Merchant psp;
    private String sellerTaxId;

    @BeforeEach
    void setUp() {
        psp = fixtures.psp();
        sellerTaxId = fixtures.legalEntity();
    }

    private BankTransaction transactionOf(InitPaymentResponse payment) {
        return transactions.findByPaymentId(payment.paymentId()).orElseThrow();
    }

    @Test
    void aReservedPaymentIsQueuedForTheStatusCallback() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = fixtures.payment(psp, sellerTaxId, PaymentFixtures.stan(), "100.00");

        cardPayments.pay(payment.paymentId(), new CardInput(buyer.card().pan(), buyer.card().expiryText(),
                buyer.card().cvv(), HOLDER));

        BankTransaction transaction = transactionOf(payment);
        var events = outbox.findByTransactionIdOrderByCreatedAtAsc(transaction.getId());
        assertEquals(1, events.size());
        CallbackOutbox event = events.get(0);
        assertEquals(OutboxStatus.PENDING, event.getStatus());
        assertEquals(0, event.getAttempts());
        assertTrue(event.getPayload().contains("\"status\":\"RESERVED\""));
        assertTrue(event.getPayload().contains("\"eventId\":\"" + event.getEventId() + "\""));
        assertTrue(event.getPayload().contains("\"merchantId\":\"" + psp.getPspMerchantId() + "\""));
        assertTrue(event.getPayload().contains("\"globalTransactionId\":\"" + transaction.getGlobalTransactionId() + "\""));
    }

    @Test
    void aFailedPaymentIsQueuedWithACoarseReason() {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = fixtures.payment(psp, sellerTaxId, PaymentFixtures.stan(), "100.00");
        String wrong = String.format("%03d", (Integer.parseInt(buyer.card().cvv()) + 1) % 1000);

        cardPayments.pay(payment.paymentId(), new CardInput(buyer.card().pan(), buyer.card().expiryText(),
                wrong, HOLDER));

        var events = outbox.findByTransactionIdOrderByCreatedAtAsc(transactionOf(payment).getId());
        assertEquals(1, events.size());
        assertTrue(events.get(0).getPayload().contains("\"status\":\"FAILED\""));
        assertTrue(events.get(0).getPayload().contains("\"failureReason\":\"INVALID_CARD_DATA\""));
    }

    @Test
    void anOpenPaymentIsNotQueued() {
        InitPaymentResponse payment = fixtures.payment(psp, sellerTaxId, PaymentFixtures.stan(), "100.00");
        assertTrue(outbox.findByTransactionIdOrderByCreatedAtAsc(transactionOf(payment).getId()).isEmpty());
    }

    @Test
    void queuingOutsideATransactionIsRefused() {
        InitPaymentResponse payment = fixtures.payment(psp, sellerTaxId, PaymentFixtures.stan(), "100.00");
        BankTransaction transaction = transactionOf(payment);
        transaction.changeStatus(BankTransactionStatus.EXPIRED);
        assertThrows(IllegalTransactionStateException.class, () -> service.enqueue(transaction));
    }

    @Test
    void theEventAndTheStatusChangeAreCommittedOrRolledBackTogether() {
        InitPaymentResponse payment = fixtures.payment(psp, sellerTaxId, PaymentFixtures.stan(), "100.00");
        UUID id = transactionOf(payment).getId();

        assertThrows(IllegalStateException.class, () -> new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> {
                    BankTransaction transaction = transactions.findById(id).orElseThrow();
                    transaction.changeStatus(BankTransactionStatus.EXPIRED);
                    transaction.setAmountRsd(new BigDecimal("100.00"));
                    transactions.saveAndFlush(transaction);
                    service.enqueue(transaction);
                    throw new IllegalStateException("something failed after queuing");
                }));

        assertEquals(BankTransactionStatus.CREATED, transactions.findById(id).orElseThrow().getStatus());
        assertTrue(outbox.findByTransactionIdOrderByCreatedAtAsc(id).isEmpty());
    }
}