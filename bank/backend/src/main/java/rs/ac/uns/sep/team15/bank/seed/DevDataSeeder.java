package rs.ac.uns.sep.team15.bank.seed;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.Base64;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.card.model.Card;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.repository.CardRepository;
import rs.ac.uns.sep.team15.bank.crypto.service.CvvService;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.validation.TaxIdValidator;
import rs.ac.uns.sep.team15.bank.issuing.generator.AccountNumberGenerator;
import rs.ac.uns.sep.team15.bank.issuing.service.CardIssuingService;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;


@Component
@Profile("dev")
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true")
public class DevDataSeeder implements ApplicationRunner {

    public static final String ACTOR = "system:seed";
    public static final String PSP_EMAIL = "psp@dev.local";
    public static final String PARKING_EMAIL = "parking@dev.local";
    public static final String WEBSHOP_EMAIL = "webshop@dev.local";
    public static final String RICH = "rich@dev.local";
    public static final String POOR = "poor@dev.local";
    public static final String EXPIRED = "expired@dev.local";
    public static final String SHARED = "shared@dev.local";

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);
    private static final List<String> BUYER_EMAILS = List.of(RICH, POOR, EXPIRED, SHARED);

    private record CardSpec(CardBrand brand, boolean expired) {
    }

    private final SeedProperties properties;
    private final BankCustomerRepository customers;
    private final AccountRepository accounts;
    private final MerchantRepository merchants;
    private final CardRepository cards;
    private final AccountNumberGenerator accountNumbers;
    private final CardIssuingService issuing;
    private final EncryptionService encryption;
    private final CvvService cvvService;
    private final Clock clock;
    private final TransactionTemplate tx;

    public DevDataSeeder(SeedProperties properties, BankCustomerRepository customers,
                         AccountRepository accounts, MerchantRepository merchants, CardRepository cards,
                         AccountNumberGenerator accountNumbers, CardIssuingService issuing,
                         EncryptionService encryption, CvvService cvvService, Clock clock,
                         PlatformTransactionManager transactionManager) {
        this.properties = properties;
        this.customers = customers;
        this.accounts = accounts;
        this.merchants = merchants;
        this.cards = cards;
        this.accountNumbers = accountNumbers;
        this.issuing = issuing;
        this.encryption = encryption;
        this.cvvService = cvvService;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        tx.executeWithoutResult(status -> seed());
        tx.executeWithoutResult(status -> printTestCards());
    }

    private void seed() {
        seedMerchant(properties.psp());
        seedLegalEntity(properties.parking(), PARKING_EMAIL);
        seedLegalEntity(properties.webshop(), WEBSHOP_EMAIL);

        seedBuyer(RICH, "Petar Petrovic", "1000000.00", List.of(new CardSpec(CardBrand.VISA, false)));
        seedBuyer(POOR, "Ana Anic", "100.00", List.of(new CardSpec(CardBrand.MASTERCARD, false)));
        seedBuyer(EXPIRED, "Marko Markovic", "50000.00", List.of(new CardSpec(CardBrand.DINACARD, true)));
        seedBuyer(SHARED, "Jovana Jovanovic", "10000.00", List.of(
                new CardSpec(CardBrand.VISA, false),
                new CardSpec(CardBrand.MASTERCARD, false),
                new CardSpec(CardBrand.DINACARD, false)));
    }

    private void seedMerchant(SeedProperties.MerchantSeed seed) {
        requireValidHmacKey(seed);
        requireValidTaxId(seed.taxId(), seed.name());
        Merchant merchant = merchants.findByPspMerchantId(seed.merchantId()).orElseGet(() -> {
            BankCustomer customer = findOrCreateCustomer(PSP_EMAIL, seed.name(), CustomerType.BUSINESS, seed.taxId());
            Merchant created = new Merchant();
            created.setPspMerchantId(seed.merchantId());
            created.setName(seed.name());
            created.setPspCustomer(customer);
            findOrCreateAccount(customer, "0.00");
            return created;
        });
        merchant.setHmacKeyCiphertext(
                encryption.encrypt(EncryptionPurpose.MERCHANT_HMAC_KEY, seed.merchantId(), seed.hmacKey()));
        merchant.setCallbackUrl(seed.callbackUrl());
        merchant.setActive(true);
        merchants.save(merchant);
    }

    private void seedLegalEntity(SeedProperties.LegalEntitySeed seed, String email) {
        requireValidTaxId(seed.taxId(), seed.name());
        BankCustomer customer = findOrCreateCustomer(email, seed.name(), CustomerType.BUSINESS, seed.taxId());
        findOrCreateAccount(customer, "0.00");
    }

    private void seedBuyer(String email, String fullName, String balance, List<CardSpec> cardSpecs) {
        BankCustomer customer = findOrCreateCustomer(email, fullName, CustomerType.INDIVIDUAL, null);
        Account account = findOrCreateAccount(customer, balance);
        if (cards.findByAccountId(account.getId()).isEmpty()) {
            for (CardSpec spec : cardSpecs) {
                if (spec.expired()) {
                    issuing.issue(ACTOR, account, fullName, spec.brand(), YearMonth.now(clock).minusMonths(2));
                } else {
                    issuing.issue(ACTOR, account, fullName, spec.brand());
                }
            }
        }
    }

    private BankCustomer findOrCreateCustomer(String email, String fullName, CustomerType type, String taxId) {
        return customers.findByEmail(email).orElseGet(() -> {
            BankCustomer customer = new BankCustomer();
            customer.setCustomerType(type);
            customer.setFullName(fullName);
            customer.setEmail(email);
            customer.setTaxId(taxId);
            return customers.save(customer);
        });
    }

    private Account findOrCreateAccount(BankCustomer customer, String balance) {
        List<Account> existing = accounts.findByCustomerId(customer.getId());
        if (!existing.isEmpty()) {
            return existing.get(0);
        }
        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(accountNumbers.next());
        account.setCurrency("RSD");
        account.setBalance(new BigDecimal(balance));
        return accounts.save(account);
    }

    private static void requireValidTaxId(String taxId, String name) {
        if (!TaxIdValidator.isValid(taxId)) {
            throw new IllegalStateException("Seed tax ID for " + name + " is not a valid PIB");
        }
    }

    private static void requireValidHmacKey(SeedProperties.MerchantSeed seed) {
        try {
            if (Base64.getDecoder().decode(seed.hmacKey()).length == 32) {
                return;
            }
        } catch (IllegalArgumentException e) {
        }
        throw new IllegalStateException("Seed HMAC key for " + seed.merchantId()
                + " must be Base64 and exactly 32 bytes");
    }

    private void printTestCards() {
        StringBuilder out = new StringBuilder("\n=== DEV TEST CARDS (fictional, development profile only) ===\n");
        for (String email : BUYER_EMAILS) {
            customers.findByEmail(email).ifPresent(customer ->
                    accounts.findByCustomerId(customer.getId()).forEach(account ->
                            cards.findByAccountId(account.getId()).forEach(card ->
                                    out.append(describe(email, account, card)).append('\n'))));
        }
        out.append("=== PSP ").append(properties.psp().merchantId())
                .append("  sellers (PIB): ").append(properties.parking().taxId())
                .append(", ").append(properties.webshop().taxId()).append(" ===");
        log.info(out.toString());
    }

    private String describe(String email, Account account, Card card) {
        String pan = encryption.decrypt(EncryptionPurpose.CARD_PAN, card.getPanHash(), card.getPanCiphertext());
        String cvv = cvvService.derive(pan, card.getExpiryMonth(), card.getExpiryYear());
        return String.format("%-18s PAN %s  exp %02d/%02d  CVV %s  name %-18s balance %s RSD",
                email, pan, card.getExpiryMonth(), card.getExpiryYear() % 100, cvv,
                card.getCardholderName(), account.getBalance().toPlainString());
    }
}