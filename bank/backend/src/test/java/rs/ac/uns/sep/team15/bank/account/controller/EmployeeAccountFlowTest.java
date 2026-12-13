package rs.ac.uns.sep.team15.bank.account.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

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
import rs.ac.uns.sep.team15.bank.card.model.Card;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.repository.CardRepository;
import rs.ac.uns.sep.team15.bank.card.validation.CardInputValidator;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.crypto.service.CustomerPiiService;
import rs.ac.uns.sep.team15.bank.crypto.service.PanHashService;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.model.IdentificationDocumentType;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.employee.EmployeeFixtures;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;
import rs.ac.uns.sep.team15.bank.employee.service.PasswordHasher;
import rs.ac.uns.sep.team15.bank.employee.service.PasswordPolicy;
import rs.ac.uns.sep.team15.bank.issuing.generator.AccountNumberGenerator;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EmployeeAccountFlowTest {

    private static final String CUSTOMER_URL = "/api/employee/customers";
    private static final String ACCOUNT_URL = "/api/employee/accounts/";

    @Autowired MockMvc mvc;
    @Autowired EmployeeFixtures fixtures;
    @Autowired BankCustomerRepository customers;
    @Autowired AccountRepository accounts;
    @Autowired CardRepository cards;
    @Autowired AuditEventRepository audits;
    @Autowired AccountNumberGenerator accountNumbers;
    @Autowired PasswordHasher hasher;
    @Autowired PasswordPolicy passwordPolicy;
    @Autowired CustomerPiiService customerPii;
    @Autowired EncryptionService encryption;
    @Autowired PanHashService panHash;

    @BeforeEach
    void clean() {
        fixtures.reset();
    }

    private String token(EmployeeRole role) {
        BankEmployee employee = fixtures.enrolled(role);
        return fixtures.token(employee, TokenPhase.FULL);
    }

    private ResultActions post(String path, String token, String json) throws Exception {
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (json != null) {
            request.content(json);
        }
        return mvc.perform(request);
    }

    private ResultActions issueCard(String accountId, String token, UUID key, String brand) throws Exception {
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post(ACCOUNT_URL + accountId + "/cards")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"brand\":\"" + brand + "\"}");
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (key != null) {
            request.header("Idempotency-Key", key.toString());
        }
        return mvc.perform(request);
    }

    private static String read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
    }

    private static String openRequest(String email, String firstName, String lastName, String jmbg) {
        return """
                {"firstName":"%s","lastName":"%s","jmbg":"%s","dateOfBirth":"1990-01-02",
                "nationality":"Serbian","country":"Serbia","city":"Novi Sad","street":"Main Street",
                "streetNumber":"12A","postalCode":"21000","email":"%s","phoneNumber":"+381641234567",
                "identificationDocumentType":"IDENTITY_CARD","identificationDocumentNumber":"AB123456",
                "identificationDocumentExpiryDate":"2099-01-02"}
                """.formatted(firstName, lastName, jmbg, email);
    }

    @Test
    void employeeOpensAnIndividualRsdAccountAndReceivesTemporaryPasswordOnce() throws Exception {
        String employee = token(EmployeeRole.EMPLOYEE);

        ResultActions opened = post(CUSTOMER_URL, employee,
                openRequest("Person@bank.example", "Mila", "Milic", "0201990123450"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.customer.email").value("person@bank.example"))
                .andExpect(jsonPath("$.customer.fullName").value("Mila Milic"))
                .andExpect(jsonPath("$.customer.jmbg").doesNotExist())
                .andExpect(jsonPath("$.customer.jmbgHash").doesNotExist())
                .andExpect(jsonPath("$.customer.identificationDocumentNumber").doesNotExist())
                .andExpect(jsonPath("$.account.currency").value("RSD"))
                .andExpect(jsonPath("$.account.balance").value(0))
                .andExpect(jsonPath("$.temporaryPassword").isNotEmpty());

        String temporaryPassword = read(opened, "$.temporaryPassword");
        UUID customerId = UUID.fromString(read(opened, "$.customer.id"));
        UUID accountId = UUID.fromString(read(opened, "$.account.id"));
        BankCustomer customer = customers.findById(customerId).orElseThrow();
        Account account = accounts.findById(accountId).orElseThrow();
        assertEquals(CustomerType.INDIVIDUAL, customer.getCustomerType());
        assertEquals("person@bank.example", customer.getEmail());
        assertEquals("Mila", customer.getFirstName());
        assertEquals("Milic", customer.getLastName());
        assertEquals(LocalDate.of(1990, 1, 2), customer.getDateOfBirth());
        assertEquals("Serbian", customer.getNationality());
        assertEquals("Serbia", customer.getCountry());
        assertEquals("Novi Sad", customer.getCity());
        assertEquals("Main Street", customer.getStreet());
        assertEquals("12A", customer.getStreetNumber());
        assertEquals("21000", customer.getPostalCode());
        assertEquals("+381641234567", customer.getPhoneNumber());
        assertEquals(IdentificationDocumentType.IDENTITY_CARD, customer.getIdentificationDocumentType());
        assertEquals(LocalDate.of(2099, 1, 2), customer.getIdentificationDocumentExpiryDate());
        assertEquals(customerPii.hashJmbg("0201990123450"), customer.getJmbgHash());
        assertFalse(customer.getJmbgCiphertext().contains("0201990123450"));
        assertFalse(customer.getIdentificationDocumentNumberCiphertext().contains("AB123456"));
        assertEquals("0201990123450", encryption.decrypt(EncryptionPurpose.CUSTOMER_JMBG,
                customerId.toString(), customer.getJmbgCiphertext()));
        assertEquals("AB123456", encryption.decrypt(EncryptionPurpose.CUSTOMER_DOCUMENT_NUMBER,
                customerId.toString(), customer.getIdentificationDocumentNumberCiphertext()));
        assertEquals(BigDecimal.ZERO.setScale(4), account.getBalance());
        assertEquals(BigDecimal.ZERO.setScale(4), account.getReservedBalance());
        assertTrue(AccountNumberGenerator.isValid(account.getAccountNumber()));
        assertTrue(passwordPolicy.isValid(temporaryPassword, customer.getEmail()));
        assertTrue(hasher.matches(temporaryPassword, customer.getPasswordHash()));
        assertTrue(audits.findByResourceIdOrderByCreatedAtAsc(customerId.toString()).stream()
                .anyMatch(event -> event.getAction() == AuditAction.CUSTOMER_CREATED));
        assertTrue(audits.findByResourceIdOrderByCreatedAtAsc(accountId.toString()).stream()
                .anyMatch(event -> event.getAction() == AuditAction.ACCOUNT_OPENED));

        post(CUSTOMER_URL, employee, openRequest("person@bank.example", "Mila", "Milic", "0201990123476"))
                .andExpect(status().isConflict());
        post(CUSTOMER_URL, employee, openRequest("other@bank.example", "Mila", "Milic", "0201990123450"))
                .andExpect(status().isConflict());
        assertEquals(customerId, customers.findByEmail("person@bank.example").orElseThrow().getId());
        assertTrue(customers.findByEmail("other@bank.example").isEmpty());
        assertEquals(1, accounts.findByCustomerId(customerId).size());
    }

    @Test
    void personalAccountOpeningRequiresCompleteValidIdentityDetails() throws Exception {
        String employee = token(EmployeeRole.EMPLOYEE);

        post(CUSTOMER_URL, employee, "{\"email\":\"person@bank.example\",\"fullName\":\"Mila Milic\"}")
                .andExpect(status().isBadRequest());
        post(CUSTOMER_URL, employee, openRequest("person@bank.example", "Mila", "Milic", "123456789012"))
                .andExpect(status().isBadRequest());
        post(CUSTOMER_URL, employee, openRequest("person@bank.example", "Mila", "Milic", "0201990123450")
                .replace("1990-01-02", "2099-01-02"))
                .andExpect(status().isBadRequest());
        post(CUSTOMER_URL, employee, openRequest("person@bank.example", "Mila", "Milic", "0201990123450")
                .replace("2099-01-02", "2020-01-02"))
                .andExpect(status().isBadRequest());
        post(CUSTOMER_URL, employee, openRequest("person@bank.example", "Mila", "Milic", "0201990123451"))
                .andExpect(status().isBadRequest());
        post(CUSTOMER_URL, employee, openRequest("person@bank.example", "Mila", "Milic", "0201990123450")
                .replace("1990-01-02", "1990-01-03"))
                .andExpect(status().isBadRequest());
        assertTrue(customers.findByEmail("person@bank.example").isEmpty());
    }

    @Test
    void cardIssuanceReturnsOneTimeSecretsAndIsIdempotentByRequestKey() throws Exception {
        String employee = token(EmployeeRole.EMPLOYEE);
        ResultActions opened = post(CUSTOMER_URL, employee,
                openRequest("mila@bank.example", "Mila", "Milic", "0201990123468"))
                .andExpect(status().isCreated());
        String accountId = read(opened, "$.account.id");
        UUID idempotencyKey = UUID.randomUUID();

        ResultActions issued = issueCard(accountId, employee, idempotencyKey, "VISA")
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.pan").isNotEmpty())
                .andExpect(jsonPath("$.cvv").isNotEmpty());
        String pan = read(issued, "$.pan");
        String cvv = read(issued, "$.cvv");
        UUID cardId = UUID.fromString(read(issued, "$.cardId"));
        assertTrue(CardInputValidator.isValidPan(pan));
        assertTrue(cvv.matches("\\d{3}"));
        assertTrue(read(issued, "$.expiry").matches("\\d{2}/\\d{2}"));

        Card stored = cards.findById(cardId).orElseThrow();
        assertEquals(idempotencyKey, stored.getIssuanceRequestId());
        assertEquals(pan.substring(pan.length() - 4), stored.getLast4());
        assertFalse(stored.getPanCiphertext().contains(pan));
        assertEquals(pan, encryption.decrypt(EncryptionPurpose.CARD_PAN, panHash.hash(pan), stored.getPanCiphertext()));
        assertTrue(audits.findByResourceIdOrderByCreatedAtAsc(cardId.toString()).stream()
                .anyMatch(event -> event.getAction() == AuditAction.CARD_ISSUED));

        issueCard(accountId, employee, idempotencyKey, "VISA").andExpect(status().isConflict());
        assertEquals(1, cards.findByAccountId(UUID.fromString(accountId)).size());
    }

    @Test
    void invalidInputAndUnauthorizedCallsDoNotCreateCustomersOrCards() throws Exception {
        String employee = token(EmployeeRole.EMPLOYEE);
        post(CUSTOMER_URL, employee, "{\"email\":\"bad\",\"fullName\":\"\"}")
                .andExpect(status().isBadRequest());
        post(CUSTOMER_URL, null, "{\"email\":\"a@bank.example\",\"fullName\":\"A Person\"}")
                .andExpect(status().isUnauthorized());
        assertTrue(customers.findByEmail("a@bank.example").isEmpty());

        Account account = individualAccount("valid-person@bank.example", "Valid Person");
        issueCard(account.getId().toString(), employee, UUID.randomUUID(), "UNKNOWN")
                .andExpect(status().isBadRequest());
        issueCard(UUID.randomUUID().toString(), employee, UUID.randomUUID(), "VISA")
                .andExpect(status().isNotFound());
        issueCard(account.getId().toString(), employee, null, "VISA").andExpect(status().isBadRequest());
        assertTrue(cards.findByAccountId(account.getId()).isEmpty());
    }

    @Test
    void cardsAreNotIssuedToBusinessAccounts() throws Exception {
        String employee = token(EmployeeRole.EMPLOYEE);
        BankCustomer business = new BankCustomer();
        business.setCustomerType(CustomerType.BUSINESS);
        business.setFullName("Business Account");
        business.setEmail("business@bank.example");
        business.setTaxId(String.format("%09d", Math.floorMod(UUID.randomUUID().hashCode(), 1_000_000_000)));
        customers.saveAndFlush(business);
        Account account = new Account();
        account.setCustomer(business);
        account.setAccountNumber(accountNumbers.next());
        account.setCurrency("RSD");
        account = accounts.saveAndFlush(account);

        issueCard(account.getId().toString(), employee, UUID.randomUUID(), "VISA")
                .andExpect(status().isBadRequest());
        assertTrue(cards.findByAccountId(account.getId()).isEmpty());
    }

    private Account individualAccount(String email, String name) {
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(CustomerType.INDIVIDUAL);
        customer.setFullName(name);
        customer.setEmail(email);
        customers.saveAndFlush(customer);

        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(accountNumbers.next());
        account.setCurrency("RSD");
        return accounts.saveAndFlush(account);
    }
}