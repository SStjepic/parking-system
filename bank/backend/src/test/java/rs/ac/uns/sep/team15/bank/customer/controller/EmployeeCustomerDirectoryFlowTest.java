package rs.ac.uns.sep.team15.bank.customer.controller;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerTokenPhase;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerTokenService;
import rs.ac.uns.sep.team15.bank.employee.EmployeeFixtures;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EmployeeCustomerDirectoryFlowTest {

    private static final String BASE = "/api/employee/customers";

    @Autowired MockMvc mvc;
    @Autowired EmployeeFixtures employeeFixtures;
    @Autowired BankCustomerRepository customers;
    @Autowired AccountRepository accounts;
    @Autowired CustomerTokenService customerTokens;
    @Autowired AuditEventRepository audits;

    @Test
    void fullEmployeeCanSearchCustomersAndSeeAccountBalancesWithoutSensitiveIdentityData() throws Exception {
        BankEmployee employee = employeeFixtures.enrolled(EmployeeRole.EMPLOYEE);
        String search = "Directory-" + UUID.randomUUID();
        BankCustomer customer = createCustomer(search + " Example", "directory-" + UUID.randomUUID() + "@bank.test");
        Account account = createAccount(customer, "125.0000", "25.0000");

        String response = mvc.perform(get(BASE)
                        .header("Authorization", "Bearer " + employeeFixtures.token(employee, TokenPhase.FULL))
                        .param("q", search))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.items[0].fullName").value(customer.getFullName()))
                .andExpect(jsonPath("$.items[0].accounts[0].accountNumber").value(account.getAccountNumber()))
                .andExpect(jsonPath("$.items[0].accounts[0].balance").value("125.0000"))
                .andExpect(jsonPath("$.items[0].accounts[0].availableBalance").value("100.0000"))
                .andExpect(jsonPath("$.items[0].jmbg").doesNotExist())
                .andExpect(jsonPath("$.items[0].identificationDocumentNumber").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertFalse(response.contains("encrypted-jmbg-test-value"));
        assertFalse(response.contains("encrypted-document-test-value"));
        assertFalse(response.contains("panCiphertext"));
        assertFalse(response.contains("cvv"));
        assertTrue(audits.findByResourceIdOrderByCreatedAtAsc("page:0:employee:" + employee.getId()).stream()
                .anyMatch(event -> event.getAction() == AuditAction.CUSTOMER_DIRECTORY_VIEWED));
    }

    @Test
    void directoryIsUnavailableToAnonymousAndCustomerPrincipals() throws Exception {
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());

        BankCustomer customer = createCustomer("Directory Customer", "customer-" + UUID.randomUUID() + "@bank.test");
        String customerToken = customerTokens.issue(customer, CustomerTokenPhase.FULL).token();
        mvc.perform(get(BASE).header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void directoryPaginationAndFiltersBoundResults() throws Exception {
        BankEmployee employee = employeeFixtures.enrolled(EmployeeRole.EMPLOYEE);
        String search = "Directory-" + UUID.randomUUID();
        for (int index = 0; index < 3; index++) {
            createCustomer(search + " " + index, "directory-" + UUID.randomUUID() + "@bank.test");
        }
        String token = employeeFixtures.token(employee, TokenPhase.FULL);

        mvc.perform(get(BASE).header("Authorization", "Bearer " + token)
                        .param("q", search).param("type", "INDIVIDUAL").param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(true));
        mvc.perform(get(BASE).header("Authorization", "Bearer " + token)
                        .param("q", search).param("type", "INDIVIDUAL").param("page", "2").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get(BASE).header("Authorization", "Bearer " + token)
                        .param("q", search).param("type", "BUSINESS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get(BASE).header("Authorization", "Bearer " + token).param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void fullEmployeeCanLoadFirstDirectoryPageWithoutFilters() throws Exception {
        BankEmployee employee = employeeFixtures.enrolled(EmployeeRole.EMPLOYEE);
        String customerName = "Unfiltered Directory " + UUID.randomUUID();
        createCustomer(customerName, "unfiltered-" + UUID.randomUUID() + "@bank.test");

        mvc.perform(get(BASE)
                        .header("Authorization", "Bearer " + employeeFixtures.token(employee, TokenPhase.FULL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.items.length()").value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.totalElements").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
    }

    private BankCustomer createCustomer(String fullName, String email) {
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(CustomerType.INDIVIDUAL);
        customer.setFullName(fullName);
        customer.setEmail(email);
        customer.setJmbgCiphertext("encrypted-jmbg-test-value");
        customer.setIdentificationDocumentNumberCiphertext("encrypted-document-test-value");
        return customers.saveAndFlush(customer);
    }

    private Account createAccount(BankCustomer customer, String balance, String reservedBalance) {
        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber("T" + UUID.randomUUID().toString().replace("-", ""));
        account.setCurrency("RSD");
        account.setBalance(new BigDecimal(balance));
        account.setReservedBalance(new BigDecimal(reservedBalance));
        return accounts.saveAndFlush(account);
    }
}