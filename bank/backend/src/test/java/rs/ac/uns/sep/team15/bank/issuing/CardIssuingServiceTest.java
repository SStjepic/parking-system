package rs.ac.uns.sep.team15.bank.issuing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;
import java.util.Random;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.card.model.Card;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.validation.CardInputValidator;
import rs.ac.uns.sep.team15.bank.card.repository.CardRepository;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.crypto.service.CvvService;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.crypto.service.PanHashService;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.issuing.generator.AccountNumberGenerator;
import rs.ac.uns.sep.team15.bank.issuing.generator.CardExpiryGenerator;
import rs.ac.uns.sep.team15.bank.issuing.generator.PanGenerator;
import rs.ac.uns.sep.team15.bank.issuing.service.CardIssuingService;
import rs.ac.uns.sep.team15.bank.issuing.service.IssuedCard;

@SpringBootTest
@ActiveProfiles("test")
class CardIssuingServiceTest {

    @Autowired
    CardIssuingService service;
    @Autowired CardRepository cards;
    @Autowired AccountRepository accounts;
    @Autowired BankCustomerRepository customers;
    @Autowired AuditEventRepository audit;
    @Autowired
    CardExpiryGenerator expiryGenerator;
    @Autowired PanHashService panHashService;
    @Autowired CvvService cvvService;
    @Autowired EncryptionService encryptionService;
    @Autowired AuditService auditService;
    @Autowired
    AccountNumberGenerator accountNumbers;

    private Account newAccount() {
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(CustomerType.INDIVIDUAL);
        customer.setFullName("Issuing Test");
        customer.setEmail(UUID.randomUUID() + "@test.local");
        customers.save(customer);

        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(accountNumbers.next());
        account.setCurrency("RSD");
        return accounts.save(account);
    }

    @Test
    void issuedCardIsStoredEncryptedAndReturnedOnce() {
        IssuedCard issued = service.issue("employee:test", newAccount(), "Petar Petrović", CardBrand.VISA);

        assertEquals(16, issued.pan().length());
        assertTrue(CardInputValidator.isValidPan(issued.pan()));
        assertEquals("PETAR PETROVIC", issued.cardHolderName());
        assertTrue(issued.cvv().matches("\\d{3}"));
        assertEquals(expiryGenerator.generate(), issued.expiry());

        Card stored = cards.findById(issued.cardId()).orElseThrow();
        assertEquals(panHashService.hash(issued.pan()), stored.getPanHash());
        assertEquals(issued.pan().substring(12), stored.getLast4());
        assertFalse(stored.getPanCiphertext().contains(issued.pan()));
        assertEquals(issued.pan(), encryptionService.decrypt(
                EncryptionPurpose.CARD_PAN, stored.getPanHash(), stored.getPanCiphertext()));
        assertEquals(issued.expiry().getMonthValue(), stored.getExpiryMonth());
        assertEquals(issued.expiry().getYear(), stored.getExpiryYear());
        assertEquals("PETAR PETROVIC", stored.getCardholderName());
    }

    @Test
    void cvvVerifiesAgainstTheStoredCard() {
        IssuedCard issued = service.issue("employee:test", newAccount(), "Ana Anic", CardBrand.MASTERCARD);
        assertTrue(cvvService.verify(issued.pan(), issued.expiry().getMonthValue(),
                issued.expiry().getYear(), issued.cvv()));
        assertEquals(5, issued.expiryText().length());
    }

    @Test
    void explicitExpiryIsUsed() {
        IssuedCard issued = service.issue("system:test", newAccount(), "Marko Markovic",
                CardBrand.DINACARD, YearMonth.of(2020, 1));
        assertEquals(YearMonth.of(2020, 1), issued.expiry());
        assertEquals("01/20", issued.expiryText());
    }

    @Test
    void issuingIsAudited() {
        IssuedCard issued = service.issue("employee:auditor", newAccount(), "Ana Anic", CardBrand.VISA);
        var events = audit.findByResourceIdOrderByCreatedAtAsc(issued.cardId().toString());
        assertEquals(1, events.size());
        assertEquals(AuditAction.CARD_ISSUED, events.get(0).getAction());
        assertEquals("employee:auditor", events.get(0).getActorId());
    }

    @Test
    void collidingNumberIsRegenerated() {
        CardIssuingService seeded = new CardIssuingService(cards, new PanGenerator(new Random(11)),
                expiryGenerator, panHashService, cvvService, encryptionService, auditService);
        IssuedCard first = seeded.issue("system:test", newAccount(), "Ana Anic", CardBrand.VISA);

        CardIssuingService sameSeed = new CardIssuingService(cards, new PanGenerator(new Random(11)),
                expiryGenerator, panHashService, cvvService, encryptionService, auditService);
        IssuedCard second = sameSeed.issue("system:test", newAccount(), "Ana Anic", CardBrand.VISA);

        assertNotEquals(first.pan(), second.pan());
        assertTrue(CardInputValidator.isValidPan(second.pan()));
    }

    @Test
    void unprintableNameIsRejected() {
        assertThrows(BadRequestException.class,
                () -> service.issue("system:test", newAccount(), "12345", CardBrand.VISA));
    }

    @Test
    void unsavedAccountIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.issue("system:test", new Account(), "Ana Anic", CardBrand.VISA));
    }

    @Test
    void toStringDoesNotLeakCardData() {
        IssuedCard issued = service.issue("system:test", newAccount(), "Ana Anic", CardBrand.VISA);
        assertFalse(issued.toString().contains(issued.pan()));
        assertFalse(issued.toString().contains(issued.cvv()));
    }
}