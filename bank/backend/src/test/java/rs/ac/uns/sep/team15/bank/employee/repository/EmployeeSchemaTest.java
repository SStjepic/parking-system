package rs.ac.uns.sep.team15.bank.employee.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeStatus;

@SpringBootTest
@ActiveProfiles("test")
class EmployeeSchemaTest {

    @Autowired BankEmployeeRepository employees;

    @BeforeEach
    void clean() {
        employees.deleteAll();
    }

    private BankEmployee employee(String email, EmployeeRole role) {
        BankEmployee employee = new BankEmployee();
        employee.setEmail(email);
        employee.setFullName("Test Employee");
        employee.setRole(role);
        employee.setPasswordHash("hash");
        employee.setCreatedBy("test");
        return employee;
    }

    private static String unique() {
        return UUID.randomUUID() + "@bank.example";
    }

    @Test
    void anEmployeeIsStoredWithSafeDefaults() {
        BankEmployee saved = employees.saveAndFlush(employee(unique(), EmployeeRole.EMPLOYEE));
        BankEmployee loaded = employees.findById(saved.getId()).orElseThrow();

        assertEquals(EmployeeRole.EMPLOYEE, loaded.getRole());
        assertEquals(EmployeeStatus.ACTIVE, loaded.getStatus());
        assertTrue(loaded.isMustChangePassword());
        assertFalse(loaded.isMfaEnabled());
        assertEquals(0, loaded.getFailedLoginAttempts());
        assertNull(loaded.getSingleAdminKey());
        assertNull(loaded.getTotpSecretCiphertext());
    }

    @Test
    void theEmailIsStoredInLowerCaseAndFoundThatWay() {
        BankEmployee saved = employees.saveAndFlush(employee("  Marko.Markovic@Bank.Example ", EmployeeRole.EMPLOYEE));
        assertEquals("marko.markovic@bank.example", saved.getEmail());
        assertTrue(employees.findByEmail("marko.markovic@bank.example").isPresent());
        assertTrue(employees.existsByEmail("marko.markovic@bank.example"));
    }

    @Test
    void twoSpellingsOfOneAddressAreTheSameAccount() {
        employees.saveAndFlush(employee("Ana@Bank.Example", EmployeeRole.EMPLOYEE));
        assertThrows(DataIntegrityViolationException.class,
                () -> employees.saveAndFlush(employee("ana@bank.example", EmployeeRole.EMPLOYEE)));
    }

    @Test
    void thereCanBeOnlyOneAdministrator() {
        BankEmployee admin = employees.saveAndFlush(employee(unique(), EmployeeRole.ADMIN));
        assertEquals("ADMIN", admin.getSingleAdminKey());
        assertTrue(employees.existsByRole(EmployeeRole.ADMIN));

        assertThrows(DataIntegrityViolationException.class,
                () -> employees.saveAndFlush(employee(unique(), EmployeeRole.ADMIN)));
    }

    @Test
    void manyEmployeesAreFineAlongsideTheAdministrator() {
        employees.saveAndFlush(employee(unique(), EmployeeRole.ADMIN));
        for (int i = 0; i < 3; i++) {
            employees.saveAndFlush(employee(unique(), EmployeeRole.EMPLOYEE));
        }
        assertEquals(4, employees.count());
    }

    @Test
    void theAdministratorMarkerFollowsTheRole() {
        BankEmployee employee = employee(unique(), EmployeeRole.ADMIN);
        assertEquals("ADMIN", employee.getSingleAdminKey());
        employee.setRole(EmployeeRole.EMPLOYEE);
        assertNull(employee.getSingleAdminKey());
    }

    @Test
    void mfaCannotBeSwitchedOnWithoutASecret() {
        BankEmployee employee = employee(unique(), EmployeeRole.EMPLOYEE);
        employee.setMfaEnabled(true);
        assertThrows(DataIntegrityViolationException.class, () -> employees.saveAndFlush(employee));

        BankEmployee withSecret = employee(unique(), EmployeeRole.EMPLOYEE);
        withSecret.setMfaEnabled(true);
        withSecret.setTotpSecretCiphertext("v1:iv:cipher");
        employees.saveAndFlush(withSecret);
    }

    @Test
    void failedAttemptsCannotBeNegative() {
        BankEmployee employee = employee(unique(), EmployeeRole.EMPLOYEE);
        employee.setFailedLoginAttempts(-1);
        assertThrows(DataIntegrityViolationException.class, () -> employees.saveAndFlush(employee));
    }
}