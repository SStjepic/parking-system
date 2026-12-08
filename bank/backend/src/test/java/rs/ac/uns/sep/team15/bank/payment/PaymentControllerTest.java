package rs.ac.uns.sep.team15.bank.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.auth.signature.PspSignature;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.validation.TaxIdValidator;
import rs.ac.uns.sep.team15.bank.issuing.generator.AccountNumberGenerator;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentControllerTest {

    private static final String PATH = "/api/bank/payments";

    @Autowired MockMvc mvc;
    @Autowired MerchantRepository merchants;
    @Autowired BankCustomerRepository customers;
    @Autowired AccountRepository accounts;
    @Autowired BankTransactionRepository transactions;
    @Autowired EncryptionService encryption;
    @Autowired AccountNumberGenerator accountNumbers;

    private byte[] key;
    private String merchantId;
    private String sellerTaxId;

    @BeforeEach
    void setUp() {
        key = new byte[32];
        new SecureRandom().nextBytes(key);
        merchantId = "MRC-C-" + UUID.randomUUID().toString().substring(0, 12);
        createMerchant();
        sellerTaxId = createLegalEntity("Controller Test Parking");
    }

    private static String randomTaxId() {
        String first8 = String.valueOf(ThreadLocalRandom.current().nextInt(10_000_001, 99_999_999));
        return first8 + TaxIdValidator.checkDigit(first8);
    }

    private BankCustomer newBusiness(String name) {
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(CustomerType.BUSINESS);
        customer.setFullName(name);
        customer.setEmail(UUID.randomUUID() + "@test.local");
        customer.setTaxId(randomTaxId());
        return customers.save(customer);
    }

    private Account newAccount(BankCustomer customer) {
        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(accountNumbers.next());
        account.setCurrency("RSD");
        return accounts.save(account);
    }

    private void createMerchant() {
        BankCustomer owner = newBusiness("Controller Test PSP");
        Merchant merchant = new Merchant();
        merchant.setPspMerchantId(merchantId);
        merchant.setName("Controller Test PSP");
        newAccount(owner);
        merchant.setPspCustomer(owner);
        merchant.setHmacKeyCiphertext(encryption.encrypt(EncryptionPurpose.MERCHANT_HMAC_KEY, merchantId,
                Base64.getEncoder().encodeToString(key)));
        merchant.setCallbackUrl("http://payment-processor-backend:8083/api/bank/callback");
        merchants.saveAndFlush(merchant);
    }

    private String createLegalEntity(String name) {
        BankCustomer seller = newBusiness(name);
        newAccount(seller);
        return seller.getTaxId();
    }

    private String body(String stan, String amount, String taxId) {
        return "{\"merchantId\":\"" + merchantId + "\",\"sellerTaxId\":\"" + taxId + "\",\"amount\":\"" + amount
                + "\",\"currency\":\"RSD\",\"stan\":\"" + stan + "\",\"pspTimestamp\":\"2026-11-25T09:00:00Z\","
                + "\"method\":\"CARD\",\"returnUrl\":\"http://localhost:5173/payments/return\"}";
    }

    private ResultActions signedPost(String body) throws Exception {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String signature = PspSignature.sign(key, timestamp, "POST", PATH, bytes);
        return mvc.perform(post(PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Merchant-Id", merchantId)
                .header("X-Timestamp", timestamp)
                .header("X-Signature", signature)
                .content(bytes));
    }

    private static String stan() {
        return "C" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
    }

    @Test
    void signedRequestCreatesATransactionAndTheRepeatIsReplayed() throws Exception {
        String stan = stan();
        String firstId = com.jayway.jsonpath.JsonPath.read(
                signedPost(body(stan, "100.00", sellerTaxId)).andExpect(status().isCreated())
                        .andExpect(jsonPath("$.status").value("CREATED"))
                        .andExpect(jsonPath("$.amountRsd").value("100.00"))
                        .andExpect(jsonPath("$.paymentUrl").exists())
                        .andReturn().getResponse().getContentAsString(), "$.paymentId");

        signedPost(body(stan, "100.00", sellerTaxId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value(firstId));
    }

    @Test
    void onePspCredentialCanInitiatePaymentsForMultipleBusinessCustomers() throws Exception {
        String secondSellerTaxId = createLegalEntity("Second Parking Company");
        String firstPaymentId = com.jayway.jsonpath.JsonPath.read(
                signedPost(body(stan(), "10.00", sellerTaxId)).andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(), "$.paymentId");
        String secondPaymentId = com.jayway.jsonpath.JsonPath.read(
                signedPost(body(stan(), "20.00", secondSellerTaxId)).andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(), "$.paymentId");

        BankTransaction first = transactions.findByPaymentId(firstPaymentId).orElseThrow();
        BankTransaction second = transactions.findByPaymentId(secondPaymentId).orElseThrow();
        assertEquals(sellerTaxId, first.getPayeeTaxId());
        assertEquals(secondSellerTaxId, second.getPayeeTaxId());
        assertEquals(first.getMerchant().getId(), second.getMerchant().getId());
    }

    @Test
    void responseMustNotBeCached() throws Exception {
        signedPost(body(stan(), "10.00", sellerTaxId)).andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    @Test
    void unsignedRequestIsRejected() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body(stan(), "10.00", sellerTaxId)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shapeErrorsAreReportedPerField() throws Exception {
        signedPost(body("bad stan!", "10.00", sellerTaxId)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.stan").exists());
    }

    @Test
    void unknownSellerIsABadRequestWithAGenericMessage() throws Exception {
        signedPost(body(stan(), "10.00", "999999995")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Seller could not be identified"));
    }

    @Test
    void differentDataForTheSameKeyIsAConflict() throws Exception {
        String stan = stan();
        signedPost(body(stan, "10.00", sellerTaxId)).andExpect(status().isCreated());
        signedPost(body(stan, "11.00", sellerTaxId)).andExpect(status().isConflict());
    }
}