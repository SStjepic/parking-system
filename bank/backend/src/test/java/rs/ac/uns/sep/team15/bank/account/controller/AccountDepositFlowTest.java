package rs.ac.uns.sep.team15.bank.account.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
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
import rs.ac.uns.sep.team15.bank.account.repository.AccountDepositRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.employee.EmployeeFixtures;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountDepositFlowTest {

    private static final String DEPOSIT_URL = "/api/employee/accounts/%s/deposits";

    @Autowired MockMvc mvc;
    @Autowired EmployeeFixtures employeeFixtures;
    @Autowired BankCustomerRepository customers;
    @Autowired AccountRepository accounts;
    @Autowired AccountDepositRepository deposits;
    @Autowired AuditEventRepository audits;

    @BeforeEach
    void clean() {
        deposits.deleteAll();
        employeeFixtures.reset();
    }

    @AfterEach
    void removeDepositsBeforeOtherFlowTestsResetEmployees() {
        deposits.deleteAll();
    }

    @Test
    void fullEmployeeCanDepositMoneyToAnAccount() throws Exception {
        BankEmployee employee = employeeFixtures.enrolled(EmployeeRole.EMPLOYEE);
        Account account = createAccount("RSD", "100.00", "10.00");
        UUID idempotencyKey = UUID.randomUUID();
        String code = employeeFixtures.code(employee.getId(), 0);

        ResultActions created = postDeposit(account, employee, TokenPhase.FULL, code, idempotencyKey,
                "25.50", "RSD", "Cash deposit")
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.amount").value("25.50"))
                .andExpect(jsonPath("$.balanceBefore").value("100.0000"))
                .andExpect(jsonPath("$.balanceAfter").value("125.5000"));

        String depositId = JsonPath.read(created.andReturn().getResponse().getContentAsString(), "$.depositId");
        postDeposit(account, employee, TokenPhase.FULL, null, idempotencyKey, "25.50", "RSD", "Cash deposit")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.depositId").value(depositId));
        postDeposit(account, employee, TokenPhase.FULL, null, idempotencyKey, "30.00", "RSD", "Cash deposit")
                .andExpect(status().isConflict());
        BankEmployee otherEmployee = employeeFixtures.enrolled(EmployeeRole.EMPLOYEE);
        postDeposit(account, otherEmployee, TokenPhase.FULL, null, idempotencyKey, "25.50", "RSD", "Cash deposit")
                .andExpect(status().isConflict());

        Account updated = accounts.findById(account.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("125.50").compareTo(updated.getBalance()));
        assertEquals(0, new BigDecimal("115.50").compareTo(updated.getAvailableBalance()));
        assertEquals(1, deposits.countByAccountId(account.getId()));
        assertTrue(audits.findByResourceIdOrderByCreatedAtAsc(depositId).stream()
                .anyMatch(event -> event.getAction() == AuditAction.ACCOUNT_DEPOSIT_POSTED));
    }

    @Test
    void depositRequiresPositiveAmountAndFreshUnusedTotp() throws Exception {
        BankEmployee employee = employeeFixtures.enrolled(EmployeeRole.EMPLOYEE);
        String token = employeeFixtures.token(employee, TokenPhase.FULL);
        Account account = createAccount("RSD", "100.00", "0.00");
        String code = employeeFixtures.code(employee.getId(), 0);

        postDeposit(account, token, code, UUID.randomUUID(), "0", "RSD", "Cash deposit")
                .andExpect(status().isBadRequest());
        postDeposit(account, token, code, UUID.randomUUID(), "25.50", "RSD", "Cash deposit")
                .andExpect(status().isCreated());
        postDeposit(account, token, code, UUID.randomUUID(), "10.00", "RSD", "Cash deposit")
                .andExpect(status().isForbidden());

        assertEquals(1, deposits.countByAccountId(account.getId()));
        assertEquals(0, new BigDecimal("125.50").compareTo(
                accounts.findById(account.getId()).orElseThrow().getBalance()));
    }

    @Test
    void depositRejectsCurrencyMismatchAndExcessCurrencyPrecision() throws Exception {
        Account account = createAccount("RSD", "100.00", "0.00");
        BankEmployee currencyEmployee = employeeFixtures.enrolled(EmployeeRole.EMPLOYEE);
        postDeposit(account, employeeFixtures.token(currencyEmployee, TokenPhase.FULL),
                employeeFixtures.code(currencyEmployee.getId(), 0), UUID.randomUUID(),
                "25.50", "EUR", "Cash deposit").andExpect(status().isBadRequest());

        BankEmployee scaleEmployee = employeeFixtures.enrolled(EmployeeRole.EMPLOYEE);
        postDeposit(account, employeeFixtures.token(scaleEmployee, TokenPhase.FULL),
                employeeFixtures.code(scaleEmployee.getId(), 0), UUID.randomUUID(),
                "25.501", "RSD", "Cash deposit").andExpect(status().isBadRequest());

        assertEquals(0, deposits.countByAccountId(account.getId()));
        assertEquals(0, new BigDecimal("100.00").compareTo(
                accounts.findById(account.getId()).orElseThrow().getBalance()));
    }

    @Test
    void depositsRequireAFullEmployeeTokenAndRejectUnknownAccounts() throws Exception {
        BankEmployee employee = employeeFixtures.enrolled(EmployeeRole.EMPLOYEE);
        String fullToken = employeeFixtures.token(employee, TokenPhase.FULL);
        String pendingToken = employeeFixtures.token(employee, TokenPhase.MFA_PENDING);
        Account account = createAccount("RSD", "100.00", "0.00");

        postDeposit(account, null, null, UUID.randomUUID(), "25.00", "RSD", "Cash deposit")
                .andExpect(status().isUnauthorized());
        postDeposit(account, pendingToken, null, UUID.randomUUID(), "25.00", "RSD", "Cash deposit")
                .andExpect(status().isForbidden());
        postDeposit(UUID.randomUUID(), fullToken, employeeFixtures.code(employee.getId(), 0), UUID.randomUUID(),
                "25.00", "RSD", "Cash deposit").andExpect(status().isNotFound());

        assertEquals(0, deposits.count());
        assertEquals(0, new BigDecimal("100.00").compareTo(accounts.findById(account.getId()).orElseThrow().getBalance()));
    }

    @Test
    void parallelDepositsToOneAccountDoNotLoseBalanceUpdates() throws Exception {
        BankEmployee firstEmployee = employeeFixtures.enrolled(EmployeeRole.EMPLOYEE);
        BankEmployee secondEmployee = employeeFixtures.enrolled(EmployeeRole.EMPLOYEE);
        Account account = createAccount("RSD", "10.00", "0.00");
        String firstToken = employeeFixtures.token(firstEmployee, TokenPhase.FULL);
        String secondToken = employeeFixtures.token(secondEmployee, TokenPhase.FULL);
        String firstCode = employeeFixtures.code(firstEmployee.getId(), 0);
        String secondCode = employeeFixtures.code(secondEmployee.getId(), 0);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            List<Callable<Integer>> requests = List.of(
                    () -> concurrentDeposit(account, firstToken, firstCode, ready, start),
                    () -> concurrentDeposit(account, secondToken, secondCode, ready, start));
            List<Future<Integer>> results = new ArrayList<>();
            for (Callable<Integer> request : requests) {
                results.add(executor.submit(request));
            }
            ready.await();
            start.countDown();
            assertEquals(201, results.get(0).get());
            assertEquals(201, results.get(1).get());
        } finally {
            executor.shutdownNow();
        }

        assertEquals(0, new BigDecimal("35.00").compareTo(
                accounts.findById(account.getId()).orElseThrow().getBalance()));
        assertEquals(2, deposits.countByAccountId(account.getId()));
    }

    private int concurrentDeposit(Account account, String token, String code,
                                  CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        start.await();
        return postDeposit(account, token, code, UUID.randomUUID(), "12.50", "RSD", "Cash deposit")
                .andReturn().getResponse().getStatus();
    }

    private ResultActions postDeposit(Account account, BankEmployee employee, TokenPhase phase, String code,
                                      UUID idempotencyKey, String amount, String currency, String description)
            throws Exception {
        String token = employee == null ? null : employeeFixtures.token(employee, phase);
        return postDeposit(account, token, code, idempotencyKey, amount, currency, description);
    }

    private ResultActions postDeposit(Account account, String token, String code, UUID idempotencyKey,
                                      String amount, String currency, String description) throws Exception {
        return postDeposit(account.getId(), token, code, idempotencyKey, amount, currency, description);
    }

    private ResultActions postDeposit(UUID accountId, String token, String code, UUID idempotencyKey,
                                      String amount, String currency, String description) throws Exception {
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post(DEPOSIT_URL.formatted(accountId))
                .header("Idempotency-Key", idempotencyKey.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount":"%s","currency":"%s","description":"%s"}
                        """.formatted(amount, currency, description));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (code != null) {
            request.header("X-Step-Up-Code", code);
        }
        return mvc.perform(request);
    }

    private Account createAccount(String currency, String balance, String reservedBalance) {
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(CustomerType.INDIVIDUAL);
        customer.setFullName("Deposit Test Customer");
        customer.setEmail("deposit-" + UUID.randomUUID() + "@bank.test");
        customer = customers.saveAndFlush(customer);

        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber("T" + UUID.randomUUID().toString().replace("-", ""));
        account.setCurrency(currency);
        account.setBalance(new BigDecimal(balance));
        account.setReservedBalance(new BigDecimal(reservedBalance));
        return accounts.saveAndFlush(account);
    }
}