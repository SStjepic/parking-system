package rs.ac.uns.sep.team15.bank.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.card.model.Card;
import rs.ac.uns.sep.team15.bank.card.validation.CardInputValidator;
import rs.ac.uns.sep.team15.bank.card.repository.CardRepository;
import rs.ac.uns.sep.team15.bank.crypto.service.CvvService;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.crypto.service.PanHashService;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;

@SpringBootTest
@ActiveProfiles({"dev", "test"})
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class DevDataSeederTest {

    @Autowired DevDataSeeder seeder;
    @Autowired SeedProperties seedProperties;
    @Autowired BankCustomerRepository customers;
    @Autowired AccountRepository accounts;
    @Autowired CardRepository cards;
    @Autowired MerchantRepository merchants;
    @Autowired EncryptionService encryption;
    @Autowired CvvService cvvService;
    @Autowired PanHashService panHashService;

    private Account accountOf(String email) {
        var customer = customers.findByEmail(email).orElseThrow();
        return accounts.findByCustomerId(customer.getId()).get(0);
    }

    @Test
    void pspIsSeededWithFixedIdAndWorkingKey() {
        SeedProperties.MerchantSeed seed = seedProperties.psp();
        Merchant merchant = merchants.findByPspMerchantId(seed.merchantId()).orElseThrow();
        assertEquals("MRC-DEV-PSP", merchant.getPspMerchantId());
        assertTrue(merchant.isActive());
        assertEquals(seed.callbackUrl(), merchant.getCallbackUrl());
        assertEquals(seed.taxId(), merchant.getPspCustomer().getTaxId());
        assertEquals("RSD", accountOf(DevDataSeeder.PSP_EMAIL).getCurrency());
        assertEquals(seed.hmacKey(), encryption.decrypt(
                EncryptionPurpose.MERCHANT_HMAC_KEY, seed.merchantId(), merchant.getHmacKeyCiphertext()));
    }

    @Test
    void legalEntitiesCanBeFoundByTaxIdAndHaveTheirOwnAccounts() {
        BankCustomer parking = customers.findByTaxId(seedProperties.parking().taxId()).orElseThrow();
        BankCustomer webshop = customers.findByTaxId(seedProperties.webshop().taxId()).orElseThrow();
        BankCustomer psp = customers.findByTaxId(seedProperties.psp().taxId()).orElseThrow();
        assertEquals(CustomerType.BUSINESS, parking.getCustomerType());
        assertEquals(CustomerType.BUSINESS, webshop.getCustomerType());
        assertEquals(CustomerType.BUSINESS, psp.getCustomerType());
        assertNotEquals(psp.getId(), parking.getId());
        assertNotEquals(psp.getId(), webshop.getId());

        Account parkingAccount = accounts.findByCustomerId(parking.getId()).get(0);
        Account webshopAccount = accounts.findByCustomerId(webshop.getId()).get(0);
        assertEquals("RSD", parkingAccount.getCurrency());
        assertEquals("RSD", webshopAccount.getCurrency());
        assertNotEquals(parkingAccount.getId(), webshopAccount.getId());
    }

    @Test
    void naturalPersonsHaveNoTaxId() {
        for (String email : List.of(DevDataSeeder.RICH, DevDataSeeder.POOR,
                DevDataSeeder.EXPIRED, DevDataSeeder.SHARED)) {
            assertEquals(CustomerType.INDIVIDUAL, customers.findByEmail(email).orElseThrow().getCustomerType());
            assertNull(customers.findByEmail(email).orElseThrow().getTaxId());
        }
    }

    @Test
    void buyersHaveTheExpectedBalancesAndCards() {
        assertEquals(0, new BigDecimal("1000000.00").compareTo(accountOf(DevDataSeeder.RICH).getBalance()));
        assertEquals(0, new BigDecimal("100.00").compareTo(accountOf(DevDataSeeder.POOR).getBalance()));
        assertEquals(0, new BigDecimal("50000.00").compareTo(accountOf(DevDataSeeder.EXPIRED).getBalance()));
        assertEquals(0, new BigDecimal("10000.00").compareTo(accountOf(DevDataSeeder.SHARED).getBalance()));

        assertEquals(1, cards.findByAccountId(accountOf(DevDataSeeder.RICH).getId()).size());
        assertEquals(1, cards.findByAccountId(accountOf(DevDataSeeder.POOR).getId()).size());
        assertEquals(3, cards.findByAccountId(accountOf(DevDataSeeder.SHARED).getId()).size());
    }

    @Test
    void everySeededAccountIsInDinars() {
        for (String email : List.of(DevDataSeeder.RICH, DevDataSeeder.POOR, DevDataSeeder.EXPIRED,
                DevDataSeeder.SHARED, DevDataSeeder.PSP_EMAIL, DevDataSeeder.PARKING_EMAIL,
                DevDataSeeder.WEBSHOP_EMAIL)) {
            assertEquals("RSD", accountOf(email).getCurrency());
        }
    }

    @Test
    void expiredBuyerHasAnExpiredCard() {
        Card card = cards.findByAccountId(accountOf(DevDataSeeder.EXPIRED).getId()).get(0);
        YearMonth expiry = YearMonth.of(card.getExpiryYear(), card.getExpiryMonth());
        assertTrue(expiry.isBefore(YearMonth.now(ZoneOffset.UTC)));
    }

    @Test
    void seededCardsAreConsistent() {
        for (Card card : cards.findByAccountId(accountOf(DevDataSeeder.SHARED).getId())) {
            String pan = encryption.decrypt(EncryptionPurpose.CARD_PAN, card.getPanHash(), card.getPanCiphertext());
            assertTrue(CardInputValidator.isValidPan(pan));
            assertEquals(panHashService.hash(pan), card.getPanHash());
            String cvv = cvvService.derive(pan, card.getExpiryMonth(), card.getExpiryYear());
            assertTrue(cvvService.verify(pan, card.getExpiryMonth(), card.getExpiryYear(), cvv));
        }
    }

    @Test
    void runningTheSeedNeverLogsCardData(CapturedOutput output) {
        seeder.run(new DefaultApplicationArguments());

        String logs = output.getAll();
        for (String email : List.of(DevDataSeeder.RICH, DevDataSeeder.POOR,
                DevDataSeeder.EXPIRED, DevDataSeeder.SHARED)) {
            for (Card card : cards.findByAccountId(accountOf(email).getId())) {
                String pan = encryption.decrypt(EncryptionPurpose.CARD_PAN, card.getPanHash(), card.getPanCiphertext());
                String cvv = cvvService.derive(pan, card.getExpiryMonth(), card.getExpiryYear());
                assertFalse(logs.contains(pan), "Seeder logs must not contain a PAN");
                assertFalse(logs.contains("CVV " + cvv), "Seeder logs must not label a CVV");
            }
        }
    }

    @Test
    void runningTheSeedAgainCreatesNothingNew() {
        long customersBefore = customers.count();
        long accountsBefore = accounts.count();
        long cardsBefore = cards.count();
        long merchantsBefore = merchants.count();

        seeder.run(new DefaultApplicationArguments());

        assertEquals(customersBefore, customers.count());
        assertEquals(accountsBefore, accounts.count());
        assertEquals(cardsBefore, cards.count());
        assertEquals(merchantsBefore, merchants.count());
    }
}