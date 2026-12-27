package rs.ac.uns.sep.team15.bank.ips;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerPrincipal;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerTokenPhase;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerTokenService;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.validation.CardInput;
import rs.ac.uns.sep.team15.bank.callback.repository.CallbackOutboxRepository;
import rs.ac.uns.sep.team15.bank.common.exception.*;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.ips.service.IpsPaymentService;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentRequest;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;
import rs.ac.uns.sep.team15.bank.payment.service.CardPaymentService;
import rs.ac.uns.sep.team15.bank.payment.service.PaymentInitService;
import rs.ac.uns.sep.team15.bank.payment.service.PaymentReversalService;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IpsPaymentFlowTest {
    private static final Instant NOW = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
    @Autowired PaymentFixtures fixtures;
    @Autowired PaymentInitService init;
    @Autowired IpsPaymentService ips;
    @Autowired CardPaymentService cardPayments;
    @Autowired PaymentReversalService reversals;
    @Autowired AccountRepository accounts;
    @Autowired BankCustomerRepository customers;
    @Autowired BankTransactionRepository transactions;
    @Autowired CallbackOutboxRepository callbacks;
    @Autowired MockMvc mvc;
    @MockitoBean Clock clock;
    @Autowired CustomerTokenService tokens;
    @Autowired rs.ac.uns.sep.team15.bank.employee.security.TokenService employeeTokens;

    @BeforeEach void clock() {
        when(clock.instant()).thenReturn(NOW);
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
    }

    private record Buyer(UUID accountId, String email, CustomerPrincipal authentication, String token) { }

    private Buyer buyer(String balance) {
        var fixture = fixtures.buyer(balance, "Buyer Person", CardBrand.VISA);
        var account = accounts.findById(fixture.accountId()).orElseThrow();
        var customer = customers.findById(account.getCustomer().getId()).orElseThrow();
        return new Buyer(account.getId(), customer.getEmail(), new CustomerPrincipal(customer.getId(), CustomerTokenPhase.FULL),
                tokens.issue(customer, CustomerTokenPhase.FULL).token());
    }

    private String payment(String amount) {
        var psp = fixtures.psp();
        return init.initialize(fixtures.principal(psp), new InitPaymentRequest(psp.getPspMerchantId(),
                fixtures.legalEntity(), amount, "RSD", PaymentFixtures.stan(), NOW.toString(), "QR", PaymentFixtures.RETURN_URL))
                .response().paymentId();
    }

    @Test void customerRoutesDenyAnonymousAndWrongRoles() throws Exception {
        mvc.perform(get("/api/customer/accounts")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/customer/accounts").with(user("staff").roles("STAFF"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/customer/ips/preview").contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"bad\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test void phaseTokensExpiredInvalidAndDisabledCustomersCannotPay() throws Exception {
        Buyer buyer = buyer("500");
        var customer = customers.findById(buyer.authentication().id()).orElseThrow();
        for (var phase : CustomerTokenPhase.values()) {
            if (phase == CustomerTokenPhase.FULL) continue;
            String token = tokens.issue(customer, phase).token();
            mvc.perform(post("/api/customer/ips/preview").header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"invalid\"}"))
                    .andExpect(status().isForbidden());
        }
        var employee = new rs.ac.uns.sep.team15.bank.employee.model.BankEmployee();
        employee.setId(UUID.randomUUID());
        String employeeToken = employeeTokens.issue(employee, rs.ac.uns.sep.team15.bank.employee.security.TokenPhase.FULL).token();
        mvc.perform(get("/api/customer/ips/missing").header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/customer/ips/missing").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
        when(clock.instant()).thenReturn(NOW.minusSeconds(3600));
        String expired = tokens.issue(customer, CustomerTokenPhase.FULL).token();
        when(clock.instant()).thenReturn(NOW);
        mvc.perform(get("/api/customer/ips/missing").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized());
        customer.setActive(false);
        customers.save(customer);
        mvc.perform(get("/api/customer/ips/missing").header("Authorization", "Bearer " + buyer.token()))
                .andExpect(status().isUnauthorized());
    }

    @Test void homeIsScopedToAuthenticatedCustomerAndQrIsPublicButCannotBePaidByCard() throws Exception {
        Buyer buyer = buyer("500.00");
        mvc.perform(get("/api/customer/accounts").header("Authorization", "Bearer " + buyer.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].availableBalance").value(500.0))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        String id = payment("100.00");
        mvc.perform(get("/api/bank/pay/" + id)).andExpect(jsonPath("$.method").value("QR"));
        mvc.perform(get("/api/bank/pay/" + id + "/qr.png")).andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG));
        mvc.perform(post("/api/bank/pay/" + id + "/card").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
    }

    @Test void mobileEndpointsPreviewConfirmAndCheckOwnedResult() throws Exception {
        Buyer payer = buyer("500");
        String id = payment("100.00");
        mvc.perform(post("/api/customer/ips/preview").header("Authorization", "Bearer " + payer.token())
                .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"" + ips.qr(id).payload() + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.previewId").value(id))
                .andExpect(jsonPath("$.amount").value("100.00"));
        mvc.perform(post("/api/customer/ips/" + id + "/confirm").header("Authorization", "Bearer " + payer.token())
                .contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\"http-confirm\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCESS"));
        mvc.perform(get("/api/customer/ips/" + id).header("Authorization", "Bearer " + payer.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCESS"));
        mvc.perform(get("/api/customer/ips/" + id).header("Authorization", "Bearer " + buyer("500").token()))
                .andExpect(status().isNotFound());
    }

    @Test void oneReservationOutboxAndReversalForRepeatedPayment() {
        Buyer buyer = buyer("500.00");
        String id = payment("100.00");
        var before = callbacks.count();
        var preview = ips.preview(buyer.authentication(), ips.qr(id).payload());
        assertEquals(id, preview.previewId());
        var paid = ips.confirm(buyer.authentication(), id, "request-one");
        assertEquals("SUCCESS", paid.status());
        assertEquals(paid, ips.confirm(buyer.authentication(), id, "request-one"));
        assertEquals(0, accounts.findById(buyer.accountId()).orElseThrow().getReservedBalance().compareTo(new BigDecimal("100")));
        assertEquals(before + 1, callbacks.count());
        var transaction = transactions.findByPaymentId(id).orElseThrow();
        var psp = fixturePrincipal(transaction.getMerchant().getId());
        reversals.reverse(psp, transaction.getGlobalTransactionId(), null);
        assertEquals("FAILED", ips.status(buyer.authentication(), id).status());
        assertEquals(0, accounts.findById(buyer.accountId()).orElseThrow().getReservedBalance().signum());
    }

    @Autowired rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository merchants;
    private rs.ac.uns.sep.team15.bank.auth.model.PspPrincipal fixturePrincipal(UUID id) {
        return fixtures.principal(merchants.findById(id).orElseThrow());
    }

    @Test void rejectsChangedQrExpiredPaymentsAndAnotherCustomersResult() {
        Buyer payer = buyer("500");
        Buyer other = buyer("500");
        String id = payment("100.00");
        String payload = ips.qr(id).payload();
        assertThrows(BadRequestException.class, () -> ips.preview(payer.authentication(), payload.replace("100,00", "101,00")));
        assertThrows(BadRequestException.class, () -> ips.preview(payer.authentication(), payload.replace("Fixture Seller", "Other Seller")));
        ips.confirm(payer.authentication(), id, "own");
        assertThrows(NotFoundException.class, () -> ips.status(other.authentication(), id));
        assertThrows(ConflictException.class, () -> ips.confirm(other.authentication(), id, "other"));
        String expired = payment("100.00");
        when(clock.instant()).thenReturn(NOW.plusSeconds(601));
        assertThrows(GoneException.class, () -> ips.confirm(payer.authentication(), expired, "late"));
        assertEquals("EXPIRED", ips.publicStatus(expired).status());
    }

    @Test void insufficientFundsIsFinalAndRequestCannotBeReusedForAnotherPayment() {
        Buyer payer = buyer("10");
        String id = payment("100.00");
        assertEquals("FAILED", ips.confirm(payer.authentication(), id, "one").status());
        assertEquals(0, accounts.findById(payer.accountId()).orElseThrow().getReservedBalance().signum());
        assertThrows(ConflictException.class, () -> ips.confirm(payer.authentication(), payment("1.00"), "one"));
    }

    @Test void concurrentConfirmationsOfOnePaymentReserveOnce() throws Exception {
        Buyer payer = buyer("150");
        String id = payment("100.00");
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<String> operation = () -> ips.confirm(payer.authentication(), id, "parallel").status();
            for (var result : executor.invokeAll(List.of(operation, operation))) assertEquals("SUCCESS", result.get());
        }
        assertEquals(0, accounts.findById(payer.accountId()).orElseThrow().getReservedBalance().compareTo(new BigDecimal("100")));
    }

    @Test void differentPaymentsOnOneAccountCannotOverReserve() throws Exception {
        Buyer payer = buyer("150");
        String first = payment("100.00");
        String second = payment("100.00");
        try (var executor = Executors.newFixedThreadPool(2)) {
            var results = executor.invokeAll(List.<Callable<String>>of(
                    () -> ips.confirm(payer.authentication(), first, "first").status(),
                    () -> ips.confirm(payer.authentication(), second, "second").status()));
            var outcomes = List.of(results.get(0).get(), results.get(1).get());
            assertTrue(outcomes.contains("SUCCESS"));
            assertTrue(outcomes.contains("FAILED"));
        }
        assertEquals(0, accounts.findById(payer.accountId()).orElseThrow().getReservedBalance().compareTo(new BigDecimal("100")));
    }

    @ParameterizedTest
    @CsvSource({"150.00, 1", "250.00, 2"})
    void cardAndIpsShareAvailableFundsAcrossSeparatePurchases(String balance, int expectedSuccesses) throws Exception {
        String holder = "Buyer Person";
        var buyer = fixtures.buyer(balance, holder, CardBrand.VISA);
        var account = accounts.findById(buyer.accountId()).orElseThrow();
        var principal = new CustomerPrincipal(account.getCustomer().getId(), CustomerTokenPhase.FULL);
        var psp = fixtures.psp();
        String seller = fixtures.legalEntity();
        String cardId = init.initialize(fixtures.principal(psp), new InitPaymentRequest(psp.getPspMerchantId(),
                seller, "100.00", "RSD", PaymentFixtures.stan(), NOW.toString(), "CARD", PaymentFixtures.RETURN_URL))
                .response().paymentId();
        String qrId = init.initialize(fixtures.principal(psp), new InitPaymentRequest(psp.getPspMerchantId(),
                seller, "100.00", "RSD", PaymentFixtures.stan(), NOW.toString(), "QR", PaymentFixtures.RETURN_URL))
                .response().paymentId();

        var card = buyer.card();
        var ready = new CountDownLatch(2);
        boolean cardSuccess;
        boolean qrSuccess;
        try (var executor = Executors.newFixedThreadPool(2)) {
            var cardResult = executor.submit(() -> {
                ready.countDown();
                assertTrue(ready.await(5, TimeUnit.SECONDS));
                return cardPayments.pay(cardId, new CardInput(card.pan(), card.expiryText(), card.cvv(), holder))
                        .outcome();
            });
            var qrResult = executor.submit(() -> {
                ready.countDown();
                assertTrue(ready.await(5, TimeUnit.SECONDS));
                return ips.confirm(principal, qrId, "mixed-method-payment").status();
            });
            cardSuccess = "SUCCESS".equals(cardResult.get(10, TimeUnit.SECONDS));
            qrSuccess = "SUCCESS".equals(qrResult.get(10, TimeUnit.SECONDS));
        }

        assertEquals(expectedSuccesses, (cardSuccess ? 1 : 0) + (qrSuccess ? 1 : 0));
        var expectedReserve = BigDecimal.valueOf(100L * expectedSuccesses);
        var updated = accounts.findById(buyer.accountId()).orElseThrow();
        assertEquals(0, expectedReserve.compareTo(updated.getReservedBalance()));
        assertEquals(0, new BigDecimal(balance).compareTo(updated.getBalance()));
        assertEquals(cardSuccess ? BankTransactionStatus.RESERVED : BankTransactionStatus.FAILED,
                transactions.findByPaymentId(cardId).orElseThrow().getStatus());
        assertEquals(qrSuccess ? BankTransactionStatus.RESERVED : BankTransactionStatus.FAILED,
                transactions.findByPaymentId(qrId).orElseThrow().getStatus());
    }
}
