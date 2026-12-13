package rs.ac.uns.sep.team15.bank.payment;

import java.math.BigDecimal;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.stereotype.Component;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.auth.model.PspPrincipal;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.validation.TaxIdValidator;
import rs.ac.uns.sep.team15.bank.issuing.generator.AccountNumberGenerator;
import rs.ac.uns.sep.team15.bank.issuing.service.CardIssuingService;
import rs.ac.uns.sep.team15.bank.issuing.service.IssuedCard;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentRequest;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentResponse;
import rs.ac.uns.sep.team15.bank.payment.service.PaymentInitService;

@Component
public class PaymentFixtures {

    public static final String SELLER_NAME = "Fixture Seller";
    public static final String RETURN_URL = "http://localhost:5173/payments/return";

    public record Buyer(UUID accountId, IssuedCard card) {
    }

    private final MerchantRepository merchants;
    private final BankCustomerRepository customers;
    private final AccountRepository accounts;
    private final EncryptionService encryption;
    private final AccountNumberGenerator accountNumbers;
    private final CardIssuingService issuing;
    private final PaymentInitService init;

    public PaymentFixtures(MerchantRepository merchants, BankCustomerRepository customers,
                           AccountRepository accounts, EncryptionService encryption,
                           AccountNumberGenerator accountNumbers, CardIssuingService issuing,
                           PaymentInitService init) {
        this.merchants = merchants;
        this.customers = customers;
        this.accounts = accounts;
        this.encryption = encryption;
        this.accountNumbers = accountNumbers;
        this.issuing = issuing;
        this.init = init;
    }

    public static String stan() {
        return "F" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
    }

    private static String randomTaxId() {
        String first8 = String.valueOf(ThreadLocalRandom.current().nextInt(10_000_001, 99_999_999));
        return first8 + TaxIdValidator.checkDigit(first8);
    }

    private BankCustomer business(String name) {
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(CustomerType.BUSINESS);
        customer.setFullName(name);
        customer.setEmail(UUID.randomUUID() + "@test.local");
        customer.setTaxId(randomTaxId());
        return customers.save(customer);
    }

    private Account account(BankCustomer customer, String balance) {
        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(accountNumbers.next());
        account.setCurrency("RSD");
        account.setBalance(new BigDecimal(balance));
        return accounts.save(account);
    }

    public Merchant psp() {
        return psp(new byte[32]);
    }

    public Merchant psp(byte[] hmacKey) {
        BankCustomer pspCustomer = business("Fixture PSP");
        account(pspCustomer, "0");
        Merchant merchant = new Merchant();
        merchant.setPspMerchantId("MRC-F-" + UUID.randomUUID().toString().substring(0, 12));
        merchant.setName("Fixture PSP");
        merchant.setPspCustomer(pspCustomer);
        merchant.setHmacKeyCiphertext(encryption.encrypt(EncryptionPurpose.MERCHANT_HMAC_KEY,
                merchant.getPspMerchantId(), Base64.getEncoder().encodeToString(hmacKey)));
        merchant.setCallbackUrl("http://payment-processor-backend:8083/api/bank/callback");
        return merchants.saveAndFlush(merchant);
    }

    public PspPrincipal principal(Merchant psp) {
        return new PspPrincipal(psp.getId(), psp.getPspMerchantId());
    }

    public String legalEntity() {
        BankCustomer seller = business(SELLER_NAME);
        account(seller, "0");
        return seller.getTaxId();
    }

    public Buyer buyer(String balance, String holderName, CardBrand brand) {
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(CustomerType.INDIVIDUAL);
        customer.setFullName(holderName);
        customer.setEmail(UUID.randomUUID() + "@test.local");
        customers.save(customer);
        Account account = account(customer, balance);
        IssuedCard card = issuing.issue("system:test", account, holderName, brand);
        return new Buyer(account.getId(), card);
    }

    public InitPaymentResponse payment(Merchant psp, String sellerTaxId, String stan, String amount) {
        InitPaymentRequest request = new InitPaymentRequest(psp.getPspMerchantId(), sellerTaxId, amount, "RSD",
                stan, "2026-11-25T09:00:00Z", "CARD", RETURN_URL);
        return init.initialize(principal(psp), request).response();
    }
}