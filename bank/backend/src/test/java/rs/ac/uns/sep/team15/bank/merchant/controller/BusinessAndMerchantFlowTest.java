package rs.ac.uns.sep.team15.bank.merchant.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.auth.signature.PspSignature;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.validation.TaxIdValidator;
import rs.ac.uns.sep.team15.bank.employee.EmployeeFixtures;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BusinessAndMerchantFlowTest {

    private static final String BUSINESS_URL = "/api/employee/businesses";
    private static final String MERCHANT_URL = "/api/admin/merchants";
    private static final String STATUS_PATH = "/api/bank/payments/status";
    private static final AtomicInteger TAX_SEQUENCE = new AtomicInteger(10_000_010);

    @Autowired MockMvc mvc;
    @Autowired EmployeeFixtures fixtures;
    @Autowired BankCustomerRepository customers;
    @Autowired AccountRepository accounts;
    @Autowired MerchantRepository merchants;
    @Autowired AuditEventRepository audits;
    @Autowired EncryptionService encryption;
    @Autowired Clock clock;

    @BeforeEach
    void clean() {
        fixtures.reset();
    }

    private String token(EmployeeRole role) {
        BankEmployee employee = fixtures.enrolled(role);
        return fixtures.token(employee, TokenPhase.FULL);
    }

    private ResultActions post(String path, String token, String code, String json) throws Exception {
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (code != null) {
            request.header("X-Step-Up-Code", code);
        }
        if (json != null) {
            request.content(json);
        }
        return mvc.perform(request);
    }

    private static String read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
    }

    private static String nextTaxId() {
        while (true) {
            String registration = String.format(Locale.ROOT, "%08d", TAX_SEQUENCE.getAndIncrement());
            String taxId = registration + TaxIdValidator.checkDigit(registration);
            if (TaxIdValidator.isValid(taxId)) {
                return taxId;
            }
        }
    }

    private static String businessRequest(String businessName, String taxId, String email) {
        return """
                {"businessName":"%s","taxId":"%s","email":"%s"}
                """.formatted(businessName, taxId, email);
    }

    private ResultActions openBusiness(String employeeToken, String taxId, String email) throws Exception {
        return post(BUSINESS_URL, employeeToken, null,
                businessRequest("Parking Company", taxId, email));
    }

    @Test
    void employeeOpensBusinessCustomerAndRsdAccountAndDuplicateIdentityIsRejected() throws Exception {
        String taxId = nextTaxId();
        String employee = token(EmployeeRole.EMPLOYEE);

        openBusiness(null, taxId, "no-auth@example.test").andExpect(status().isUnauthorized());
        String formattedTaxId = taxId.substring(0, 3) + " " + taxId.substring(3, 6) + "-" + taxId.substring(6);
        ResultActions opened = post(BUSINESS_URL, employee, null,
                businessRequest("Parking Company", formattedTaxId, "BIZ@Example.test"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.customer.businessName").value("Parking Company"))
                .andExpect(jsonPath("$.customer.email").value("biz@example.test"))
                .andExpect(jsonPath("$.customer.taxId").value(taxId))
                .andExpect(jsonPath("$.account.currency").value("RSD"))
                .andExpect(jsonPath("$.account.balance").value(0))
                .andExpect(jsonPath("$.temporaryPassword").doesNotExist());

        String customerId = read(opened, "$.customer.id");
        String accountId = read(opened, "$.account.id");
        BankCustomer customer = customers.findById(UUID.fromString(customerId)).orElseThrow();
        Account account = accounts.findById(UUID.fromString(accountId)).orElseThrow();
        assertEquals(CustomerType.BUSINESS, customer.getCustomerType());
        assertEquals("biz@example.test", customer.getEmail());
        assertEquals(taxId, customer.getTaxId());
        assertNull(customer.getPasswordHash());
        assertEquals(BigDecimal.ZERO.setScale(4), account.getBalance());
        assertEquals(BigDecimal.ZERO.setScale(4), account.getReservedBalance());
        assertTrue(audits.findByResourceIdOrderByCreatedAtAsc(customerId).stream()
                .anyMatch(event -> event.getAction() == AuditAction.CUSTOMER_CREATED));
        assertTrue(audits.findByResourceIdOrderByCreatedAtAsc(accountId).stream()
                .anyMatch(event -> event.getAction() == AuditAction.ACCOUNT_OPENED));

        openBusiness(employee, taxId, "another@example.test").andExpect(status().isConflict());
        openBusiness(employee, nextTaxId(), "biz@example.test").andExpect(status().isConflict());
        openBusiness(employee, "123456789", "invalid-pib@example.test").andExpect(status().isBadRequest());
        assertTrue(customers.findByEmail("invalid-pib@example.test").isEmpty());
        assertEquals(1, accounts.findByCustomerId(customer.getId()).size());
    }

    @Test
    void merchantRegistrationAndRotationRequireAdminStepUpAndCallbackValidation() throws Exception {
        String pspTaxId = nextTaxId();
        String employeeToken = token(EmployeeRole.EMPLOYEE);
        openBusiness(employeeToken, pspTaxId, UUID.randomUUID() + "@example.test")
                .andExpect(status().isCreated());
        BankEmployee admin = fixtures.enrolled(EmployeeRole.ADMIN);
        String adminToken = fixtures.token(admin, TokenPhase.FULL);
        long merchantCount = merchants.count();
        String request = """
                {"pspTaxId":"%s","callbackUrl":"http://payment-processor-backend:8083/api/callback"}
                """.formatted(pspTaxId);

        post(MERCHANT_URL, employeeToken, fixtures.code(admin.getId(), 0), request)
                .andExpect(status().isForbidden());
        post(MERCHANT_URL, adminToken, null, request).andExpect(status().isForbidden());
        post(MERCHANT_URL, adminToken, fixtures.code(admin.getId(), 0),
                request.replace("http://payment-processor-backend:8083/api/callback", "file:///etc/passwd"))
                .andExpect(status().isBadRequest());
        assertEquals(merchantCount, merchants.count());
    }

    @Test
    void pspCanHaveOnlyOneMerchantCredential() throws Exception {
        String pspTaxId = nextTaxId();
        String employeeToken = token(EmployeeRole.EMPLOYEE);
        openBusiness(employeeToken, pspTaxId, UUID.randomUUID() + "@example.test")
                .andExpect(status().isCreated());
        BankEmployee admin = fixtures.enrolled(EmployeeRole.ADMIN);
        String adminToken = fixtures.token(admin, TokenPhase.FULL);
        long merchantsBefore = merchants.count();
        String request = """
                {"pspTaxId":"%s","callbackUrl":"https://psp.example.test/api/bank/callback"}
                """.formatted(pspTaxId);

        post(MERCHANT_URL, adminToken, fixtures.code(admin.getId(), 0), request)
                .andExpect(status().isCreated());
        post(MERCHANT_URL, adminToken, fixtures.code(admin.getId(), 1), request)
                .andExpect(status().isConflict());
        assertEquals(merchantsBefore + 1, merchants.count());
    }

    @Test
    void merchantKeyIsStoredEncryptedReturnedOnceAndRotationInvalidatesTheOldKey() throws Exception {
        String sellerTaxId = nextTaxId();
        String pspTaxId = nextTaxId();
        String employeeToken = token(EmployeeRole.EMPLOYEE);
        openBusiness(employeeToken, sellerTaxId, UUID.randomUUID() + "@example.test")
                .andExpect(status().isCreated());
        openBusiness(employeeToken, pspTaxId, UUID.randomUUID() + "@example.test")
                .andExpect(status().isCreated());
        BankCustomer seller = customers.findByTaxId(sellerTaxId).orElseThrow();
        BankCustomer psp = customers.findByTaxId(pspTaxId).orElseThrow();
        BankEmployee admin = fixtures.enrolled(EmployeeRole.ADMIN);
        String adminToken = fixtures.token(admin, TokenPhase.FULL);
        String request = """
                {"pspTaxId":"%s","callbackUrl":"https://psp.example.test/api/bank/callback"}
                """.formatted(pspTaxId);

        ResultActions created = post(MERCHANT_URL, adminToken, fixtures.code(admin.getId(), 0), request)
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.merchantId").value(org.hamcrest.Matchers.matchesPattern("MRC-[A-Z2-7]{12}")))
                .andExpect(jsonPath("$.hmacKey").isNotEmpty());
        String merchantId = read(created, "$.merchantId");
        String originalKey = read(created, "$.hmacKey");
        Merchant merchant = merchants.findByPspMerchantId(merchantId).orElseThrow();
        assertEquals(psp.getId(), merchant.getPspCustomer().getId());
        assertNotEquals(seller.getId(), merchant.getPspCustomer().getId());
        assertNotEquals(originalKey, merchant.getHmacKeyCiphertext());
        assertEquals(originalKey, encryption.decrypt(EncryptionPurpose.MERCHANT_HMAC_KEY, merchantId,
                merchant.getHmacKeyCiphertext()));
        assertEquals(32, Base64.getDecoder().decode(originalKey).length);
        assertTrue(audits.findByResourceIdOrderByCreatedAtAsc(merchantId).stream()
                .anyMatch(event -> event.getAction() == AuditAction.MERCHANT_REGISTERED));
        signedStatus(merchantId, originalKey).andExpect(status().isNotFound());

        ResultActions rotated = post(MERCHANT_URL + "/" + merchantId + "/key-rotation", adminToken,
                fixtures.code(admin.getId(), 1), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.merchantId").value(merchantId))
                .andExpect(jsonPath("$.hmacKey").isNotEmpty());
        String newKey = read(rotated, "$.hmacKey");
        Merchant afterRotation = merchants.findByPspMerchantId(merchantId).orElseThrow();
        assertNotEquals(originalKey, newKey);
        assertEquals(newKey, encryption.decrypt(EncryptionPurpose.MERCHANT_HMAC_KEY, merchantId,
                afterRotation.getHmacKeyCiphertext()));
        assertEquals(401, signedStatus(merchantId, originalKey).andReturn().getResponse().getStatus());
        signedStatus(merchantId, newKey).andExpect(status().isNotFound());
        assertTrue(audits.findByResourceIdOrderByCreatedAtAsc(merchantId).stream()
                .anyMatch(event -> event.getAction() == AuditAction.MERCHANT_KEY_ROTATED));
        assertFalse(audits.findByResourceIdOrderByCreatedAtAsc(merchantId).stream()
                .anyMatch(event -> event.getResourceId().contains(originalKey)
                        || event.getResourceId().contains(newKey)));
    }

    private ResultActions signedStatus(String merchantId, String hmacKey) throws Exception {
        String timestamp = String.valueOf(clock.instant().getEpochSecond());
        String query = "merchantId=" + merchantId + "&stan=missing&pspTimestamp=2026-01-01T00:00:00Z";
        String signature = PspSignature.sign(Base64.getDecoder().decode(hmacKey), timestamp, "GET",
                STATUS_PATH + "?" + query, new byte[0]);
        return mvc.perform(get(STATUS_PATH + "?" + query)
                .header("X-Merchant-Id", merchantId)
                .header("X-Timestamp", timestamp)
                .header("X-Signature", signature));
    }
}