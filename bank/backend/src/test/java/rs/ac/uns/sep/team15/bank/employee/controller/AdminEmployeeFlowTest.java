package rs.ac.uns.sep.team15.bank.employee.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.crypto.service.EmployeePiiService;
import rs.ac.uns.sep.team15.bank.employee.EmployeeFixtures;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeStatus;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;
import rs.ac.uns.sep.team15.bank.employee.service.PasswordHasher;
import rs.ac.uns.sep.team15.bank.employee.service.PasswordPolicy;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminEmployeeFlowTest {

    private static final String BASE = "/api/admin/employees";

    @Autowired MockMvc mvc;
    @Autowired EmployeeFixtures fixtures;
    @Autowired BankEmployeeRepository employees;
    @Autowired AuditEventRepository audits;
    @Autowired PasswordHasher hasher;
    @Autowired PasswordPolicy passwordPolicy;
    @Autowired EncryptionService encryption;
    @Autowired EmployeePiiService employeePii;

    @BeforeEach
    void clean() {
        fixtures.reset();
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

    private String adminToken(BankEmployee admin) {
        return fixtures.token(admin, TokenPhase.FULL);
    }

    private static String read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
    }

    private static String employeeRequest(String email) {
        return """
                {"firstName":"New","lastName":"Employee","jmbg":"0201990123450","dateOfBirth":"1990-01-02",
                "nationality":"Serbian","country":"Serbia","city":"Novi Sad","street":"Main Street",
                "streetNumber":"12A","postalCode":"21000","email":"%s","phoneNumber":"+381641234567",
                "identificationDocumentType":"IDENTITY_CARD","identificationDocumentNumber":"AB123456",
                "identificationDocumentExpiryDate":"2099-01-02"}
                """.formatted(email);
    }

    @Test
    void adminCanCreateAndListAnEmployeeAndReceivesTemporaryPasswordOnce() throws Exception {
        BankEmployee admin = fixtures.enrolled(EmployeeRole.ADMIN);
        String token = adminToken(admin);
        String code = fixtures.code(admin.getId(), 0);

        ResultActions created = post(BASE, token, code, employeeRequest("New.Employee@bank.example"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.employee.role").value("EMPLOYEE"))
                .andExpect(jsonPath("$.employee.status").value("ACTIVE"))
                .andExpect(jsonPath("$.employee.mustChangePassword").value(true))
                .andExpect(jsonPath("$.employee.jmbg").doesNotExist())
                .andExpect(jsonPath("$.employee.identificationDocumentNumber").doesNotExist())
                .andExpect(jsonPath("$.temporaryPassword").isNotEmpty());

        String temporaryPassword = read(created, "$.temporaryPassword");
        BankEmployee employee = employees.findByEmail("new.employee@bank.example").orElseThrow();
        assertTrue(passwordPolicy.isValid(temporaryPassword, employee.getEmail()));
        assertTrue(hasher.matches(temporaryPassword, employee.getPasswordHash()));
        assertEquals("New", employee.getFirstName());
        assertEquals("Employee", employee.getLastName());
        assertEquals("0201990123450", encryption.decrypt(EncryptionPurpose.EMPLOYEE_JMBG,
                employee.getId().toString(), employee.getJmbgCiphertext()));
        assertEquals("AB123456", encryption.decrypt(EncryptionPurpose.EMPLOYEE_DOCUMENT_NUMBER,
                employee.getId().toString(), employee.getIdentificationDocumentNumberCiphertext()));
        assertEquals(employeePii.hashJmbg("0201990123450"), employee.getJmbgHash());
        assertFalse(employee.getJmbgCiphertext().contains("0201990123450"));
        assertFalse(employee.getIdentificationDocumentNumberCiphertext().contains("AB123456"));
        assertEquals("employee:" + admin.getId(), employee.getCreatedBy());
        assertEquals(1, audits.findByResourceIdOrderByCreatedAtAsc(employee.getId().toString()).stream()
                .filter(event -> event.getAction() == AuditAction.EMPLOYEE_CREATED)
                .count());

        String list = mvc.perform(get(BASE).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andReturn().getResponse().getContentAsString();
        assertTrue(list.contains("new.employee@bank.example"));
        assertFalse(list.contains(temporaryPassword));
        assertFalse(list.contains("passwordHash"));
    }

    @Test
    void employeeCreationValidatesAndUniquelyHashesJmbg() throws Exception {
        BankEmployee admin = fixtures.enrolled(EmployeeRole.ADMIN);
        String token = adminToken(admin);

        post(BASE, token, fixtures.code(admin.getId(), 0), employeeRequest("invalid@bank.example")
                .replace("0201990123450", "0201990123451"))
                .andExpect(status().isBadRequest());
        post(BASE, token, fixtures.code(admin.getId(), 0), employeeRequest("first@bank.example"))
                .andExpect(status().isCreated());
        post(BASE, token, fixtures.code(admin.getId(), 1), employeeRequest("duplicate@bank.example"))
                .andExpect(status().isConflict());
    }

    @Test
    void allMutationsRequireAnAdministratorAndAFreshUnusedTotpStep() throws Exception {
        BankEmployee admin = fixtures.enrolled(EmployeeRole.ADMIN);
        BankEmployee employee = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        String token = adminToken(admin);

        post(BASE, token, null, employeeRequest("new@bank.example"))
                .andExpect(status().isForbidden());

        post(BASE, fixtures.token(employee, TokenPhase.FULL), fixtures.code(employee.getId(), 0),
                employeeRequest("new@bank.example"))
                .andExpect(status().isForbidden());

        String code = fixtures.code(admin.getId(), 0);
        post(BASE, token, code, employeeRequest("new@bank.example"))
                .andExpect(status().isCreated());
        post(BASE, token, code, employeeRequest("another@bank.example"))
                .andExpect(status().isForbidden());

        assertEquals(1, employees.findById(admin.getId()).orElseThrow().getMfaFailedAttempts());
        assertTrue(audits.findByResourceIdOrderByCreatedAtAsc(admin.getId().toString()).stream()
                .anyMatch(event -> event.getAction() == AuditAction.EMPLOYEE_STEP_UP_FAILED));
        assertEquals(3, employees.count());
    }

    @Test
    void statusChangesInvalidateExistingSessionsAndAreAudited() throws Exception {
        BankEmployee admin = fixtures.enrolled(EmployeeRole.ADMIN);
        BankEmployee employee = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        String token = adminToken(admin);
        String employeeToken = fixtures.token(employee, TokenPhase.FULL);

        post(BASE + "/" + employee.getId() + "/deactivate", token, fixtures.code(admin.getId(), 0), null)
                .andExpect(status().isNoContent())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        assertEquals(EmployeeStatus.DISABLED, employees.findById(employee.getId()).orElseThrow().getStatus());
        mvc.perform(get("/api/employee/me").header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isUnauthorized());

        post(BASE + "/" + employee.getId() + "/activate", token, fixtures.code(admin.getId(), 1), null)
                .andExpect(status().isNoContent());
        assertEquals(EmployeeStatus.ACTIVE, employees.findById(employee.getId()).orElseThrow().getStatus());
        mvc.perform(get("/api/employee/me").header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isUnauthorized());
        var events = audits.findByResourceIdOrderByCreatedAtAsc(employee.getId().toString());
        assertTrue(events.stream().anyMatch(event -> event.getAction() == AuditAction.EMPLOYEE_DEACTIVATED));
        assertTrue(events.stream().anyMatch(event -> event.getAction() == AuditAction.EMPLOYEE_REACTIVATED));
    }

    @Test
    void passwordAndMfaResetsInvalidateSessionsAndReturnOnlyOneTimeSecrets() throws Exception {
        BankEmployee admin = fixtures.enrolled(EmployeeRole.ADMIN);
        BankEmployee employee = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        String token = adminToken(admin);
        String employeeToken = fixtures.token(employee, TokenPhase.FULL);

        ResultActions resetPassword = post(BASE + "/" + employee.getId() + "/password-reset", token,
                fixtures.code(admin.getId(), 0), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.temporaryPassword").isNotEmpty());
        String temporaryPassword = read(resetPassword, "$.temporaryPassword");
        BankEmployee afterPasswordReset = employees.findById(employee.getId()).orElseThrow();
        assertTrue(hasher.matches(temporaryPassword, afterPasswordReset.getPasswordHash()));
        assertTrue(afterPasswordReset.isMustChangePassword());
        mvc.perform(get("/api/employee/me").header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/employee/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + employee.getEmail() + "\",\"password\":\""
                                + temporaryPassword + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("PASSWORD_CHANGE"));

        post(BASE + "/" + employee.getId() + "/mfa-reset", token, fixtures.code(admin.getId(), 1), null)
                .andExpect(status().isNoContent())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        BankEmployee afterMfaReset = employees.findById(employee.getId()).orElseThrow();
        assertFalse(afterMfaReset.isMfaEnabled());
        assertNull(afterMfaReset.getTotpSecretCiphertext());
        assertNull(afterMfaReset.getLastTotpStep());
        var events = audits.findByResourceIdOrderByCreatedAtAsc(employee.getId().toString());
        assertTrue(events.stream().anyMatch(event -> event.getAction() == AuditAction.EMPLOYEE_PASSWORD_RESET));
        assertTrue(events.stream().anyMatch(event -> event.getAction() == AuditAction.EMPLOYEE_MFA_RESET));
    }

    @Test
    void employeesCannotReadTheAdminDirectoryAndAdminCannotTargetAnotherAdmin() throws Exception {
        BankEmployee admin = fixtures.enrolled(EmployeeRole.ADMIN);
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);

        mvc.perform(get(BASE).header("Authorization", "Bearer " + fixtures.token(employee, TokenPhase.FULL)))
                .andExpect(status().isForbidden());
        post(BASE + "/" + admin.getId() + "/deactivate", adminToken(admin), fixtures.code(admin.getId(), 0), null)
                .andExpect(status().isNotFound());
        assertEquals(EmployeeStatus.ACTIVE, employees.findById(admin.getId()).orElseThrow().getStatus());
    }
}