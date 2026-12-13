package rs.ac.uns.sep.team15.bank.auth;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;

import jakarta.servlet.FilterChain;
import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.auth.filter.PspAuthenticationFilter;
import rs.ac.uns.sep.team15.bank.auth.model.PspPrincipal;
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

@SpringBootTest
@ActiveProfiles("test")
class PspAuthenticationFilterTest {

    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");
    private static final long NOW_SECONDS = NOW.getEpochSecond();
    private static final String PATH = "/api/bank/payments";
    private static final byte[] BODY = "{\"amount\":\"10.00\"}".getBytes(StandardCharsets.UTF_8);

    @Autowired MerchantRepository merchants;
    @Autowired AccountRepository accounts;
    @Autowired BankCustomerRepository customers;
    @Autowired EncryptionService encryption;
    @Autowired AuditService audit;
    @Autowired AuditEventRepository auditEvents;
    @Autowired AccountNumberGenerator accountNumbers;

    private record Result(MockHttpServletResponse response, boolean chainCalled,
                          Authentication authentication, byte[] downstreamBody) {
    }

    private PspAuthenticationFilter filter;
    private byte[] key;
    private String merchantId;
    private Merchant merchant;

    @BeforeEach
    void setUp() {
        key = new byte[32];
        new SecureRandom().nextBytes(key);
        merchantId = "MRC-T-" + UUID.randomUUID().toString().substring(0, 12);
        merchant = createMerchant(merchantId, key, true);
        filter = new PspAuthenticationFilter(merchants, encryption, audit,
                Clock.fixed(NOW, ZoneOffset.UTC), 300, 1024);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private Merchant createMerchant(String id, byte[] hmacKey, boolean active) {
        String registration = String.format(Locale.ROOT, "%08d",
                ThreadLocalRandom.current().nextInt(10_000_001, 99_999_999));
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(CustomerType.BUSINESS);
        customer.setFullName("Auth Test");
        customer.setEmail(UUID.randomUUID() + "@test.local");
        customer.setTaxId(registration + TaxIdValidator.checkDigit(registration));
        customers.save(customer);

        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(accountNumbers.next());
        account.setCurrency("RSD");
        accounts.save(account);

        Merchant created = new Merchant();
        created.setPspMerchantId(id);
        created.setName("Test PSP");
        created.setPspCustomer(customer);
        created.setHmacKeyCiphertext(encryption.encrypt(EncryptionPurpose.MERCHANT_HMAC_KEY, id,
                Base64.getEncoder().encodeToString(hmacKey)));
        created.setCallbackUrl("http://payment-processor-backend:8083/api/bank/callback");
        created.setActive(active);
        return merchants.saveAndFlush(created);
    }

    private MockHttpServletRequest request(String method, String path, String query, byte[] body,
                                           String merchant, String timestamp, String signature) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRequestURI(path);
        request.setQueryString(query);
        request.setContent(body);
        if (merchant != null) {
            request.addHeader("X-Merchant-Id", merchant);
        }
        if (timestamp != null) {
            request.addHeader("X-Timestamp", timestamp);
        }
        if (signature != null) {
            request.addHeader("X-Signature", signature);
        }
        return request;
    }

    private MockHttpServletRequest signed(String method, String path, String query, byte[] body, long timestamp) {
        String target = query == null ? path : path + "?" + query;
        String signature = PspSignature.sign(key, String.valueOf(timestamp), method, target, body);
        return request(method, path, query, body, merchantId, String.valueOf(timestamp), signature);
    }

    private Result run(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();
        AtomicReference<Authentication> authentication = new AtomicReference<>();
        AtomicReference<byte[]> downstreamBody = new AtomicReference<>();
        FilterChain chain = (req, res) -> {
            called.set(true);
            authentication.set(SecurityContextHolder.getContext().getAuthentication());
            downstreamBody.set(req.getInputStream().readAllBytes());
        };
        filter.doFilter(request, response, chain);
        return new Result(response, called.get(), authentication.get(), downstreamBody.get());
    }

    private void assertRejected(Result result, int status) throws Exception {
        assertFalse(result.chainCalled());
        assertEquals(status, result.response().getStatus());
        assertTrue(result.response().getContentType().startsWith("application/json"));
    }

    @Test
    void validPostIsAuthenticatedAndTheBodyStaysReadable() throws Exception {
        Result result = run(signed("POST", PATH, null, BODY, NOW_SECONDS));

        assertTrue(result.chainCalled());
        assertEquals(200, result.response().getStatus());
        PspPrincipal principal = (PspPrincipal) result.authentication().getPrincipal();
        assertEquals(merchantId, principal.merchantId());
        assertEquals(merchant.getId(), principal.id());
        assertTrue(result.authentication().getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_PSP")));
        assertArrayEquals(BODY, result.downstreamBody());
    }

    @Test
    void validGetWithQueryStringIsAuthenticated() throws Exception {
        Result result = run(signed("GET", PATH + "/status", "stan=STAN-0001&pspTimestamp=2026-11-25T09:00:00Z",
                new byte[0], NOW_SECONDS));
        assertTrue(result.chainCalled());
    }

    @Test
    void changedQueryStringInvalidatesTheSignature() throws Exception {
        MockHttpServletRequest request = signed("GET", PATH + "/status", "stan=STAN-0001", new byte[0], NOW_SECONDS);
        request.setQueryString("stan=STAN-0002");
        assertRejected(run(request), 401);
    }

    @Test
    void missingHeadersAreRejected() throws Exception {
        String signature = PspSignature.sign(key, String.valueOf(NOW_SECONDS), "POST", PATH, BODY);
        String timestamp = String.valueOf(NOW_SECONDS);
        assertRejected(run(request("POST", PATH, null, BODY, null, timestamp, signature)), 401);
        assertRejected(run(request("POST", PATH, null, BODY, merchantId, null, signature)), 401);
        assertRejected(run(request("POST", PATH, null, BODY, merchantId, timestamp, null)), 401);
        assertRejected(run(request("POST", PATH, null, BODY, null, null, null)), 401);
    }

    @Test
    void changedBodyIsRejected() throws Exception {
        MockHttpServletRequest request = signed("POST", PATH, null, BODY, NOW_SECONDS);
        request.setContent("{\"amount\":\"99.00\"}".getBytes(StandardCharsets.UTF_8));
        assertRejected(run(request), 401);
    }

    @Test
    void wrongKeyIsRejected() throws Exception {
        byte[] otherKey = new byte[32];
        new SecureRandom().nextBytes(otherKey);
        String signature = PspSignature.sign(otherKey, String.valueOf(NOW_SECONDS), "POST", PATH, BODY);
        assertRejected(run(request("POST", PATH, null, BODY, merchantId,
                String.valueOf(NOW_SECONDS), signature)), 401);
    }

    @Test
    void timeWindowIsEnforcedInBothDirections() throws Exception {
        assertTrue(run(signed("POST", PATH, null, BODY, NOW_SECONDS - 300)).chainCalled());
        assertTrue(run(signed("POST", PATH, null, BODY, NOW_SECONDS + 300)).chainCalled());
        assertRejected(run(signed("POST", PATH, null, BODY, NOW_SECONDS - 301)), 401);
        assertRejected(run(signed("POST", PATH, null, BODY, NOW_SECONDS + 301)), 401);
    }

    @Test
    void nonNumericTimestampIsRejected() throws Exception {
        String signature = PspSignature.sign(key, "abc", "POST", PATH, BODY);
        assertRejected(run(request("POST", PATH, null, BODY, merchantId, "abc", signature)), 401);
    }

    @Test
    void unknownMerchantGetsTheSameResponseAsABadSignature() throws Exception {
        String timestamp = String.valueOf(NOW_SECONDS);
        String signature = PspSignature.sign(key, timestamp, "POST", PATH, BODY);

        Result unknown = run(request("POST", PATH, null, BODY, "MRC-DOES-NOT-EXIST", timestamp, signature));
        Result badSignature = run(request("POST", PATH, null, BODY, merchantId, timestamp, "0".repeat(64)));

        assertRejected(unknown, 401);
        assertRejected(badSignature, 401);
        assertEquals(badSignature.response().getContentAsString(), unknown.response().getContentAsString());
    }

    @Test
    void inactiveMerchantIsForbiddenOnlyAfterAValidSignature() throws Exception {
        merchant.setActive(false);
        merchants.saveAndFlush(merchant);

        assertRejected(run(signed("POST", PATH, null, BODY, NOW_SECONDS)), 403);

        MockHttpServletRequest badSignature = signed("POST", PATH, null, BODY, NOW_SECONDS);
        badSignature.removeHeader("X-Signature");
        badSignature.addHeader("X-Signature", "0".repeat(64));
        assertRejected(run(badSignature), 401);
    }

    @Test
    void oversizedBodyIsRejected() throws Exception {
        byte[] big = new byte[2000];
        assertRejected(run(signed("POST", PATH, null, big, NOW_SECONDS)), 413);
    }

    @Test
    void merchantWithAnUnreadableKeyIsNeverAuthenticated() throws Exception {
        merchant.setHmacKeyCiphertext("v1:broken:broken");
        merchants.saveAndFlush(merchant);
        assertRejected(run(signed("POST", PATH, null, BODY, NOW_SECONDS)), 401);
    }

    @Test
    void failedAuthenticationIsAudited() throws Exception {
        String unknown = "MRC-AUDIT-" + UUID.randomUUID().toString().substring(0, 12);
        String timestamp = String.valueOf(NOW_SECONDS);
        run(request("POST", PATH, null, BODY, unknown, timestamp,
                PspSignature.sign(key, timestamp, "POST", PATH, BODY)));

        var events = auditEvents.findByResourceIdOrderByCreatedAtAsc(unknown);
        assertEquals(1, events.size());
        assertEquals(AuditAction.AUTH_FAILED, events.get(0).getAction());
        assertEquals("anonymous", events.get(0).getActorId());
    }

    @Test
    void pathsOutsideTheProtectedAreaAreNotFiltered() throws Exception {
        Result health = run(request("GET", "/actuator/health", null, new byte[0], null, null, null));
        assertTrue(health.chainCalled());
        assertNull(health.authentication());

        Result form = run(request("GET", "/api/bank/pay/abc", null, new byte[0], null, null, null));
        assertTrue(form.chainCalled());
        assertNull(form.authentication());
    }

    @Test
    void similarlyNamedPathIsNotTreatedAsProtected() throws Exception {
        Result result = run(request("GET", "/api/bank/payments-other", null, new byte[0], null, null, null));
        assertTrue(result.chainCalled());
    }
}