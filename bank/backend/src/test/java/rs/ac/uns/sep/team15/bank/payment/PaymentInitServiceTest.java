package rs.ac.uns.sep.team15.bank.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.auth.model.PspPrincipal;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.common.exception.ServiceUnavailableException;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.validation.TaxIdValidator;
import rs.ac.uns.sep.team15.bank.foreign.exchange.model.ExchangeRate;
import rs.ac.uns.sep.team15.bank.foreign.exchange.repository.ExchangeRateRepository;
import rs.ac.uns.sep.team15.bank.issuing.generator.AccountNumberGenerator;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentRequest;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentResponse;
import rs.ac.uns.sep.team15.bank.payment.dto.InitResult;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;
import rs.ac.uns.sep.team15.bank.payment.service.PaymentInitService;

@SpringBootTest
@ActiveProfiles("test")
class PaymentInitServiceTest {

    @Autowired
    PaymentInitService service;
    @Autowired MerchantRepository merchants;
    @Autowired BankCustomerRepository customers;
    @Autowired AccountRepository accounts;
    @Autowired
    BankTransactionRepository transactions;
    @Autowired ExchangeRateRepository exchangeRates;
    @Autowired AuditEventRepository audit;
    @Autowired EncryptionService encryption;
    @Autowired AccountNumberGenerator accountNumbers;
    @Autowired PlatformTransactionManager transactionManager;

    private Merchant psp;
    private PspPrincipal principal;
    private String sellerTaxId;

    @BeforeEach
    void setUp() {
        psp = createPsp();
        principal = new PspPrincipal(psp.getId(), psp.getPspMerchantId());
        sellerTaxId = createLegalEntity();
    }

    private static String randomTaxId() {
        String first8 = String.valueOf(ThreadLocalRandom.current().nextInt(10_000_001, 99_999_999));
        return first8 + TaxIdValidator.checkDigit(first8);
    }

    private Account newAccount(BankCustomer customer) {
        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(accountNumbers.next());
        account.setCurrency("RSD");
        return accounts.save(account);
    }

    private Merchant createPsp() {
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(CustomerType.BUSINESS);
        customer.setFullName("Test PSP");
        customer.setEmail(UUID.randomUUID() + "@test.local");
        customer.setTaxId(randomTaxId());
        customers.save(customer);

        Merchant merchant = new Merchant();
        merchant.setPspMerchantId("MRC-T-" + UUID.randomUUID().toString().substring(0, 12));
        merchant.setName("Test PSP");
        newAccount(customer);
        merchant.setPspCustomer(customer);
        merchant.setHmacKeyCiphertext(encryption.encrypt(EncryptionPurpose.MERCHANT_HMAC_KEY,
                merchant.getPspMerchantId(), "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        merchant.setCallbackUrl("http://payment-processor-backend:8083/api/bank/callback");
        return merchants.saveAndFlush(merchant);
    }

    private String createLegalEntity() {
        String taxId = randomTaxId();
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(CustomerType.BUSINESS);
        customer.setFullName("Test Parking");
        customer.setEmail(UUID.randomUUID() + "@test.local");
        customer.setTaxId(taxId);
        customers.save(customer);
        newAccount(customer);
        return taxId;
    }

    private static String newStan() {
        return "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
    }

    private InitPaymentRequest request(String stan, String amount, String currency) {
        return new InitPaymentRequest(psp.getPspMerchantId(), sellerTaxId, amount, currency, stan,
                "2026-11-25T09:00:00Z", "CARD", "http://localhost:5173/payments/return");
    }

    private void saveEurRate() {
        exchangeRates.deleteAll();
        ExchangeRate rate = new ExchangeRate();
        rate.setCurrencyCode("EUR");
        rate.setSellRate(new BigDecimal("117.50000000"));
        rate.setSource("test");
        rate.setValidForDate(LocalDate.now());
        rate.setFetchedAt(Instant.now());
        exchangeRates.saveAndFlush(rate);
    }

    @Test
    void createsATransactionForAKnownSeller() {
        InitResult result = service.initialize(principal, request(newStan(), "250.00", "RSD"));

        assertTrue(result.created());
        InitPaymentResponse response = result.response();
        assertEquals("CREATED", response.status());
        assertEquals("250.00", response.amount());
        assertEquals("250.00", response.amountRsd());
        assertEquals("RSD", response.currency());
        assertTrue(response.paymentId().length() >= 40);
        assertTrue(response.paymentUrl().endsWith("/" + response.paymentId()));
        assertTrue(response.paymentUrl().startsWith("http://localhost:5171/pay/"));
        Instant expires = Instant.parse(response.expiresAt());
        assertTrue(expires.isAfter(Instant.now().plus(Duration.ofMinutes(9))));
        assertTrue(expires.isBefore(Instant.now().plus(Duration.ofMinutes(11))));

        BankTransaction stored = transactions.findByPaymentId(response.paymentId()).orElseThrow();
        assertEquals(BankTransactionStatus.CREATED, stored.getStatus());
        assertFalse(stored.isUsed());
        assertEquals(sellerTaxId, stored.getPayeeTaxId());
        assertEquals(0, new BigDecimal("250.00").compareTo(stored.getAmountRsd()));

        UUID payeeAccountOwner = new TransactionTemplate(transactionManager).execute(status ->
                transactions.findByPaymentId(response.paymentId()).orElseThrow()
                        .getPayeeAccount().getCustomer().getId());
        assertEquals(customers.findByTaxId(sellerTaxId).orElseThrow().getId(), payeeAccountOwner);

        var events = audit.findByResourceIdOrderByCreatedAtAsc(stored.getId().toString());
        assertEquals(1, events.size());
        assertEquals(AuditAction.PAYMENT_INITIATED, events.get(0).getAction());
    }

    @Test
    void convertsAForeignCurrencyAndLocksTheRate() {
        saveEurRate();
        InitPaymentResponse response = service.initialize(principal, request(newStan(), "10.00", "eur")).response();

        assertEquals("EUR", response.currency());
        assertEquals("10.00", response.amount());
        assertEquals("1175.00", response.amountRsd());
        assertEquals(0, new BigDecimal("117.5").compareTo(new BigDecimal(response.exchangeRate())));

        // A later change of the rate must not touch the stored transaction.
        saveEurRate();
        BankTransaction stored = transactions.findByPaymentId(response.paymentId()).orElseThrow();
        assertEquals(0, new BigDecimal("1175.00").compareTo(stored.getAmountRsd()));
    }

    @Test
    void theSameRequestIsAnsweredWithTheSameTransaction() {
        String stan = newStan();
        InitResult first = service.initialize(principal, request(stan, "100.00", "RSD"));
        InitResult second = service.initialize(principal, request(stan, "100.00", "RSD"));

        assertTrue(first.created());
        assertFalse(second.created());
        assertEquals(first.response(), second.response());
        assertEquals(1, transactions.findAll().stream().filter(t -> stan.equals(t.getStan())).count());
    }

    @Test
    void differentDataForTheSameKeyIsAConflict() {
        String stan = newStan();
        service.initialize(principal, request(stan, "100.00", "RSD"));
        assertThrows(ConflictException.class,
                () -> service.initialize(principal, request(stan, "100.01", "RSD")));
    }

    @Test
    void unknownAndMalformedTaxIdsGetTheSameResponse() {
        BadRequestException malformed = assertThrows(BadRequestException.class,
                () -> service.initialize(principal, requestWithTaxId("12345")));
        BadRequestException wrongCheckDigit = assertThrows(BadRequestException.class,
                () -> service.initialize(principal, requestWithTaxId("123456789")));
        String unknownButValid = "999999995";
        BadRequestException unknown = assertThrows(BadRequestException.class,
                () -> service.initialize(principal, requestWithTaxId(unknownButValid)));

        assertEquals(PaymentInitService.SELLER_NOT_IDENTIFIED, malformed.getMessage());
        assertEquals(malformed.getMessage(), wrongCheckDigit.getMessage());
        assertEquals(malformed.getMessage(), unknown.getMessage());
    }

    private InitPaymentRequest requestWithTaxId(String taxId) {
        return new InitPaymentRequest(psp.getPspMerchantId(), taxId, "10.00", "RSD", newStan(),
                "2026-11-25T09:00:00Z", "CARD", "http://localhost:5173/payments/return");
    }

    @Test
    void refusalsAreAuditedWithTheRealReason() {
        assertThrows(BadRequestException.class,
                () -> service.initialize(principal, requestWithTaxId("999999995")));
        boolean recorded = audit.findByResourceIdOrderByCreatedAtAsc("SELLER_NOT_FOUND").stream()
                .anyMatch(e -> e.getAction() == AuditAction.PAYMENT_INIT_REJECTED
                        && e.getActorId().equals("merchant:" + psp.getPspMerchantId()));
        assertTrue(recorded);
    }

    @Test
    void merchantIdInTheBodyMustMatchTheCredentials() {
        InitPaymentRequest foreign = new InitPaymentRequest("MRC-SOMEONE-ELSE", sellerTaxId, "10.00", "RSD",
                newStan(), "2026-11-25T09:00:00Z", "CARD", "http://localhost:5173/payments/return");
        assertThrows(BadRequestException.class, () -> service.initialize(principal, foreign));
    }

    @Test
    void unsupportedPaymentMethodsAreRejected() {
        InitPaymentRequest unsupported = new InitPaymentRequest(psp.getPspMerchantId(), sellerTaxId, "10.00", "RSD",
                newStan(), "2026-11-25T09:00:00Z", "PAYPAL", "http://localhost:5173/payments/return");
        assertThrows(BadRequestException.class, () -> service.initialize(principal, unsupported));
    }

    @Test
    void malformedFieldsAreRejected() {
        String url = "http://localhost:5173/payments/return";
        String time = "2026-11-25T09:00:00Z";
        String id = psp.getPspMerchantId();
        List<InitPaymentRequest> bad = List.of(
                new InitPaymentRequest(id, sellerTaxId, "10.00", "RSD", "bad stan!", time, "CARD", url),
                new InitPaymentRequest(id, sellerTaxId, "10.00", "RSD", "S".repeat(33), time, "CARD", url),
                new InitPaymentRequest(id, sellerTaxId, "10.00", "RSD", newStan(), "yesterday", "CARD", url),
                new InitPaymentRequest(id, sellerTaxId, "10.00", "RSD", newStan(), "2026-11-25 09:00:00", "CARD", url),
                new InitPaymentRequest(id, sellerTaxId, "10,00", "RSD", newStan(), time, "CARD", url),
                new InitPaymentRequest(id, sellerTaxId, "-5.00", "RSD", newStan(), time, "CARD", url),
                new InitPaymentRequest(id, sellerTaxId, "0.00", "RSD", newStan(), time, "CARD", url),
                new InitPaymentRequest(id, sellerTaxId, "10.00", "RS", newStan(), time, "CARD", url),
                new InitPaymentRequest(id, sellerTaxId, "10.00", "RSD", newStan(), time, "CASH", url),
                new InitPaymentRequest(id, sellerTaxId, "10.00", "RSD", newStan(), time, "CARD", "javascript:alert(1)"),
                new InitPaymentRequest(id, sellerTaxId, "10.001", "RSD", newStan(), time, "CARD", url),
                new InitPaymentRequest(id, sellerTaxId, null, "RSD", newStan(), time, "CARD", url));
        for (InitPaymentRequest request : bad) {
            assertThrows(BadRequestException.class, () -> service.initialize(principal, request), request.toString());
        }
        assertThrows(BadRequestException.class, () -> service.initialize(principal, null));
    }

    @Test
    void unsupportedCurrencyAndMissingRateAreReportedDifferently() {
        assertThrows(BadRequestException.class,
                () -> service.initialize(principal, request(newStan(), "10.00", "GBP")));

        exchangeRates.deleteAll();
        assertThrows(ServiceUnavailableException.class,
                () -> service.initialize(principal, request(newStan(), "10.00", "CHF")));
    }

    @Test
    void parallelIdenticalRequestsCreateExactlyOneTransaction() throws Exception {
        String stan = newStan();
        int threads = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<InitResult>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            Callable<InitResult> task = () -> {
                start.await();
                return service.initialize(principal, request(stan, "42.00", "RSD"));
            };
            futures.add(executor.submit(task));
        }
        start.countDown();

        List<InitResult> results = new ArrayList<>();
        for (Future<InitResult> future : futures) {
            results.add(future.get());
        }
        executor.shutdown();

        assertEquals(1, results.stream().filter(InitResult::created).count());
        assertEquals(1, results.stream().map(r -> r.response().paymentId()).distinct().count());
        assertEquals(1, transactions.findAll().stream().filter(t -> stan.equals(t.getStan())).count());
    }
}