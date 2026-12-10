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

@SpringBootTest(properties = {
        "app.seed.enabled=true",
        "app.seed.ips-temporary-password=Temporary-IPS-2026-Pass",
        "app.seed.psp.name=Test PSP", "app.seed.psp.tax-id=100000016",
        "app.seed.psp.merchant-id=MRC-DEV-PSP",
        "app.seed.psp.hmac-key=ZGV2LW9ubHktbWVyY2hhbnQta2V5LWVuYy0zMmJ5dGU=",
        "app.seed.psp.callback-url=http://localhost:5173/callback",
        "app.seed.parking.name=Test Parking", "app.seed.parking.tax-id=100000024",
        "app.seed.webshop.name=Test Webshop", "app.seed.webshop.tax-id=100000032"
})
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

    @Autowired rs.ac.uns.sep.team15.bank.employee.service.PasswordHasher hasher;

    @Test
    void ipsSeedStartsWithTemporaryPasswordAndDoesNotResetExistingState() {
        var customer = customers.findByEmail(DevDataSeeder.IPS_FUNDED).orElseThrow();
        assertTrue(hasher.matches("Temporary-IPS-2026-Pass", customer.getPasswordHash()));
        assertNull(customer.getPasswordChangedAt());
        assertFalse(customer.isMfaEnabled());
        customer.setPasswordHash(hasher.hash("Changed-Password-2027"));
        customer.setPasswordChangedAt(java.time.Instant.parse("2026-12-10T10:00:00Z"));
        customer.setTotpSecretCiphertext(encryption.encrypt(EncryptionPurpose.CUSTOMER_TOTP_SECRET,
                customer.getId().toString(), "JBSWY3DPEHPK3PXP"));
        customer.setMfaEnabled(true);
        customer.setActive(false);
        customers.save(customer);
        Account account = accountOf(DevDataSeeder.IPS_FUNDED);
        account.setBalance(new BigDecimal("750.00"));
        account.setReservedBalance(new BigDecimal("50.00"));
        accounts.save(account);
        Merchant merchant = merchants.findByPspMerchantId(seedProperties.psp().merchantId()).orElseThrow();
        merchant.setActive(false);
        merchant.setCallbackUrl("http://localhost:5173/changed");
        String ciphertext = merchant.getHmacKeyCiphertext();
        merchants.save(merchant);
        seeder.run(new DefaultApplicationArguments());
        assertTrue(hasher.matches("Changed-Password-2027", customer.getPasswordHash()));
        assertTrue(customer.isMfaEnabled());
        assertFalse(customer.isActive());
        assertEquals(0, account.getBalance().compareTo(new BigDecimal("750")));
        assertEquals(0, account.getReservedBalance().compareTo(new BigDecimal("50")));
        assertFalse(merchant.isActive());
        assertEquals(ciphertext, merchant.getHmacKeyCiphertext());
        assertEquals("http://localhost:5173/changed", merchant.getCallbackUrl());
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