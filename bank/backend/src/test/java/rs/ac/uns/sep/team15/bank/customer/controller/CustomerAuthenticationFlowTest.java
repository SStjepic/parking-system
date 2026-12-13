package rs.ac.uns.sep.team15.bank.customer.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.auth.mfa.TotpService;
import rs.ac.uns.sep.team15.bank.card.model.Card;
import rs.ac.uns.sep.team15.bank.card.repository.CardRepository;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeStatus;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;
import rs.ac.uns.sep.team15.bank.employee.security.IssuedToken;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;
import rs.ac.uns.sep.team15.bank.employee.security.TokenService;
import rs.ac.uns.sep.team15.bank.employee.service.PasswordHasher;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CustomerAuthenticationFlowTest {

    private static final String AUTH = "/api/customer/auth";
    private static final String TEMPORARY_PASSWORD = "Temporary-Pass-2026";
    private static final String NEW_PASSWORD = "Customer-Strong-Pass-2027";

    @Autowired MockMvc mvc;
    @Autowired BankCustomerRepository customers;
    @Autowired AccountRepository accounts;
    @Autowired CardRepository cards;
    @Autowired BankEmployeeRepository employees;
    @Autowired PasswordHasher hasher;
    @Autowired TotpService totp;
    @Autowired TokenService employeeTokens;

    @Test
    void customerMustChangePasswordAndCompleteMfaBeforeReadingOwnMaskedData() throws Exception {
        BankCustomer customer = newCustomer();
        Account account = newAccount(customer, "RSD", "125.0000", "25.0000");
        Card card = newCard(account, "4242");
        BankCustomer otherCustomer = newCustomer();
        Account otherAccount = newAccount(otherCustomer, "RSD", "50.0000", "0.0000");
        newCard(otherAccount, "1111");

        String passwordPhase = read(login(customer, TEMPORARY_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.phase").value("PASSWORD_CHANGE")), "$.token");
        getWith("/api/customer/me", passwordPhase).andExpect(status().isForbidden());

        String setupPhase = read(postJson(AUTH + "/password", passwordPhase,
                "{\"currentPassword\":\"" + TEMPORARY_PASSWORD + "\",\"newPassword\":\""
                        + NEW_PASSWORD + "\"}")
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.phase").value("MFA_SETUP")), "$.token");
        postJson(AUTH + "/password", passwordPhase,
                "{\"currentPassword\":\"" + TEMPORARY_PASSWORD + "\",\"newPassword\":\""
                        + NEW_PASSWORD + "\"}")
                .andExpect(status().isUnauthorized());
        ResultActions setup = postJson(AUTH + "/mfa/setup", setupPhase, null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.otpauthUri").value(startsWith("otpauth://totp/")));
        String secret = read(setup, "$.secret");
        String firstCode = totp.codeAt(secret, totp.currentStep());
        String full = read(postJson(AUTH + "/mfa/confirm", setupPhase, codeBody(firstCode))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.phase").value("FULL")), "$.token");

        getWith("/api/customer/me", full)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.email").value(customer.getEmail()))
                .andExpect(jsonPath("$.fullName").value(customer.getFullName()))
                .andExpect(jsonPath("$.jmbg").doesNotExist())
                .andExpect(jsonPath("$.identificationDocumentNumber").doesNotExist());
        getWith("/api/employee/me", full).andExpect(status().isUnauthorized());
        getWith("/api/customer/accounts", full)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$", org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath("$[0].accountNumber").value(account.getAccountNumber()))
                .andExpect(jsonPath("$[0].balance").value(125.0))
                .andExpect(jsonPath("$[0].availableBalance").value(100.0));
        ResultActions cardResponse = getWith("/api/customer/accounts/" + account.getId() + "/cards", full)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath("$[0].last4").value("4242"));
        String cardJson = cardResponse.andReturn().getResponse().getContentAsString();
        assertFalse(cardJson.contains(card.getPanHash()));
        assertFalse(cardJson.contains("panCiphertext"));
        assertFalse(cardJson.toLowerCase().contains("cvv"));
        getWith("/api/customer/accounts/" + otherAccount.getId() + "/cards", full)
                .andExpect(status().isNotFound());

        String pending = read(login(customer, NEW_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("MFA_PENDING")), "$.token");
        getWith("/api/customer/me", pending).andExpect(status().isForbidden());
        postJson(AUTH + "/mfa/verify", pending, codeBody(firstCode)).andExpect(status().isUnauthorized());
        String nextCode = totp.codeAt(secret, totp.currentStep() + 1);
        String verified = read(postJson(AUTH + "/mfa/verify", pending, codeBody(nextCode))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.phase").value("FULL")), "$.token");
        getWith("/api/customer/me", verified).andExpect(status().isOk());
    }

    @Test
    void repeatedBadPasswordsLockCustomerLogin() throws Exception {
        BankCustomer customer = newCustomer();

        for (int attempt = 0; attempt < 5; attempt++) {
            login(customer, "Wrong-Pass-2026").andExpect(status().isUnauthorized());
        }
        login(customer, TEMPORARY_PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void repeatedBadMfaCodesLockCustomerVerification() throws Exception {
        BankCustomer customer = newCustomer();
        String passwordPhase = read(login(customer, TEMPORARY_PASSWORD).andExpect(status().isOk()), "$.token");
        String setupPhase = read(postJson(AUTH + "/password", passwordPhase,
                "{\"currentPassword\":\"" + TEMPORARY_PASSWORD + "\",\"newPassword\":\""
                        + NEW_PASSWORD + "\"}").andExpect(status().isOk()), "$.token");
        String secret = read(postJson(AUTH + "/mfa/setup", setupPhase, null).andExpect(status().isOk()), "$.secret");
        String enrollmentCode = totp.codeAt(secret, totp.currentStep());
        postJson(AUTH + "/mfa/confirm", setupPhase, codeBody(enrollmentCode)).andExpect(status().isOk());
        String pending = read(login(customer, NEW_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("MFA_PENDING")), "$.token");

        String invalidCode = invalidCode(secret);
        for (int attempt = 0; attempt < 5; attempt++) {
            postJson(AUTH + "/mfa/verify", pending, codeBody(invalidCode)).andExpect(status().isUnauthorized());
        }
        String validCode = totp.codeAt(secret, totp.currentStep() + 1);
        postJson(AUTH + "/mfa/verify", pending, codeBody(validCode)).andExpect(status().isUnauthorized());
    }

    @Test
    void deactivatingCustomerRevokesLoginAndExistingToken() throws Exception {
        BankCustomer customer = newCustomer();
        String full = fullToken(customer);
        customer = customers.findById(customer.getId()).orElseThrow();
        customer.setActive(false);
        customers.saveAndFlush(customer);

        login(customer, TEMPORARY_PASSWORD).andExpect(status().isUnauthorized());
        getWith("/api/customer/me", full).andExpect(status().isUnauthorized());
    }

    @Test
    void employeeTokensCannotAuthenticateCustomerRoutes() throws Exception {
        BankEmployee employee = new BankEmployee();
        employee.setEmail("employee-" + UUID.randomUUID() + "@example.test");
        employee.setFullName("Test Employee");
        employee.setRole(EmployeeRole.EMPLOYEE);
        employee.setStatus(EmployeeStatus.ACTIVE);
        employee.setPasswordHash(hasher.hash(TEMPORARY_PASSWORD));
        employee.setCreatedBy("test");
        employee = employees.saveAndFlush(employee);
        IssuedToken token = employeeTokens.issue(employee, TokenPhase.FULL);

        getWith("/api/customer/me", token.token()).andExpect(status().isUnauthorized());
    }

    private BankCustomer newCustomer() {
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(CustomerType.INDIVIDUAL);
        customer.setFullName("Test Customer");
        customer.setEmail("customer-" + UUID.randomUUID() + "@example.test");
        customer.setPasswordHash(hasher.hash(TEMPORARY_PASSWORD));
        return customers.saveAndFlush(customer);
    }

    private Account newAccount(BankCustomer customer, String currency, String balance, String reservedBalance) {
        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber("AC" + UUID.randomUUID().toString().replace("-", ""));
        account.setCurrency(currency);
        account.setBalance(new BigDecimal(balance));
        account.setReservedBalance(new BigDecimal(reservedBalance));
        return accounts.saveAndFlush(account);
    }

    private Card newCard(Account account, String last4) {
        Card card = new Card();
        card.setAccount(account);
        card.setPanCiphertext("encrypted-pan-not-for-read");
        card.setPanHash(UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", ""));
        card.setLast4(last4);
        card.setExpiryMonth((short) 12);
        card.setExpiryYear((short) 2030);
        card.setCardholderName("Test Customer");
        return cards.saveAndFlush(card);
    }

    private ResultActions login(BankCustomer customer, String password) throws Exception {
        return postJson(AUTH + "/login", null,
                "{\"email\":\"" + customer.getEmail() + "\",\"password\":\"" + password + "\"}");
    }

    private String fullToken(BankCustomer customer) throws Exception {
        String passwordPhase = read(login(customer, TEMPORARY_PASSWORD).andExpect(status().isOk()), "$.token");
        String setupPhase = read(postJson(AUTH + "/password", passwordPhase,
                "{\"currentPassword\":\"" + TEMPORARY_PASSWORD + "\",\"newPassword\":\""
                        + NEW_PASSWORD + "\"}").andExpect(status().isOk()), "$.token");
        String secret = read(postJson(AUTH + "/mfa/setup", setupPhase, null).andExpect(status().isOk()), "$.secret");
        String code = totp.codeAt(secret, totp.currentStep());
        return read(postJson(AUTH + "/mfa/confirm", setupPhase, codeBody(code))
                .andExpect(status().isOk()), "$.token");
    }

    private ResultActions postJson(String path, String token, String json) throws Exception {
        MockHttpServletRequestBuilder request = post(path).contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (json != null) {
            request.content(json);
        }
        return mvc.perform(request);
    }

    private ResultActions getWith(String path, String token) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + token));
    }

    private static String codeBody(String code) {
        return "{\"code\":\"" + code + "\"}";
    }

    private String invalidCode(String secret) {
        for (int code = 0; code < 1_000_000; code++) {
            String candidate = String.format(Locale.ROOT, "%06d", code);
            if (totp.matchingStep(secret, candidate).isEmpty()) {
                return candidate;
            }
        }
        throw new IllegalStateException("No invalid code found");
    }

    private static String read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
    }
}