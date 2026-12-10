package rs.ac.uns.sep.team15.bank.employee.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ActiveProfiles;

import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeStatus;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;

@SpringBootTest
@ActiveProfiles("test")
class AdminBootstrapServiceTest {

    private static final String PASSWORD = "Initial-Admin-Pass-2026";

    @Autowired BankEmployeeRepository employees;
    @Autowired PasswordPolicy policy;
    @Autowired PasswordHasher hasher;
    @Autowired AuditService audit;
    @Autowired AuditEventRepository auditEvents;
    @Autowired Environment environment;

    @BeforeEach
    void clean() {
        employees.deleteAll();
    }

    private AdminBootstrapService service(String email, String password, Environment env) {
        return new AdminBootstrapService(employees, policy, hasher, audit, env, email, password);
    }

    private AdminBootstrapService service(String email, String password) {
        return service(email, password, environment);
    }

    private static String email() {
        return "admin-" + UUID.randomUUID() + "@bank.example";
    }

    @Test
    void createsTheAdministratorWhenNoneExists() {
        String email = email();

        assertTrue(service(email, PASSWORD).ensureAdmin());

        BankEmployee admin = employees.findByEmail(email).orElseThrow();
        assertEquals(EmployeeRole.ADMIN, admin.getRole());
        assertEquals(EmployeeStatus.ACTIVE, admin.getStatus());
        assertTrue(admin.isMustChangePassword());
        assertFalse(admin.isMfaEnabled());
        assertNull(admin.getTotpSecretCiphertext());
        assertEquals("ADMIN", admin.getSingleAdminKey());
        assertEquals("system:bootstrap", admin.getCreatedBy());
        assertTrue(hasher.matches(PASSWORD, admin.getPasswordHash()));
        assertFalse(admin.getPasswordHash().contains(PASSWORD));
    }

    @Test
    void theCreationIsAudited() {
        String email = email();
        service(email, PASSWORD).ensureAdmin();

        BankEmployee admin = employees.findByEmail(email).orElseThrow();
        var events = auditEvents.findByResourceIdOrderByCreatedAtAsc(admin.getId().toString());
        assertEquals(1, events.size());
        assertEquals(AuditAction.EMPLOYEE_CREATED, events.get(0).getAction());
        assertEquals("system:bootstrap", events.get(0).getActorId());
    }

    @Test
    void theEmailIsStoredInLowerCase() {
        service("  Admin.Upper@Bank.Example ", PASSWORD).ensureAdmin();
        assertTrue(employees.findByEmail("admin.upper@bank.example").isPresent());
    }

    @Test
    void doesNothingWhenAnAdministratorAlreadyExists() {
        AdminBootstrapService service = service(email(), PASSWORD);
        assertTrue(service.ensureAdmin());
        assertFalse(service.ensureAdmin());
        assertFalse(service(email(), PASSWORD).ensureAdmin());
        assertEquals(1, employees.count());
    }

    @Test
    void anExistingEmployeeDoesNotStopTheAdministratorFromBeingCreated() {
        BankEmployee employee = new BankEmployee();
        employee.setEmail(email());
        employee.setFullName("Just An Employee");
        employee.setRole(EmployeeRole.EMPLOYEE);
        employee.setPasswordHash("hash");
        employee.setCreatedBy("test");
        employees.saveAndFlush(employee);

        assertTrue(service(email(), PASSWORD).ensureAdmin());
        assertEquals(2, employees.count());
        assertTrue(employees.existsByRole(EmployeeRole.ADMIN));
    }

    @Test
    void doesNothingWithoutConfiguration() {
        assertFalse(service("", PASSWORD).ensureAdmin());
        assertFalse(service(email(), "").ensureAdmin());
        assertFalse(service(null, null).ensureAdmin());
        assertEquals(0, employees.count());
    }

    @Test
    void refusesAnInvalidEmailAddress() {
        for (String email : List.of("not-an-email", "a@b", "@bank.example", "a b@bank.example")) {
            assertThrows(IllegalStateException.class, () -> service(email, PASSWORD).ensureAdmin(), email);
        }
        assertEquals(0, employees.count());
    }

    @Test
    void refusesAPasswordThatBreaksThePolicy() {
        assertThrows(IllegalStateException.class, () -> service(email(), "short1").ensureAdmin());
        assertThrows(IllegalStateException.class, () -> service(email(), "NoDigitsInThisOne").ensureAdmin());
        assertThrows(IllegalStateException.class, () -> service(email(), "a1".repeat(40)).ensureAdmin());
        assertEquals(0, employees.count());
    }

    @Test
    void refusesTheDevelopmentPasswordOutsideDevAndTest() {
        MockEnvironment production = new MockEnvironment();
        production.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class,
                () -> service(email(), AdminBootstrapService.DEV_INITIAL_PASSWORD, production).ensureAdmin());
        assertEquals(0, employees.count());

        assertTrue(service(email(), AdminBootstrapService.DEV_INITIAL_PASSWORD).ensureAdmin());
        employees.deleteAll();
        assertTrue(service(email(), PASSWORD, production).ensureAdmin());
    }

    @Test
    void severalInstancesStartingTogetherCreateExactlyOneAdministrator() throws Exception {
        int instances = 4;
        ExecutorService executor = Executors.newFixedThreadPool(instances);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < instances; i++) {
            AdminBootstrapService service = service(email(), PASSWORD);
            futures.add(executor.submit(() -> {
                go.await();
                return service.ensureAdmin();
            }));
        }
        go.countDown();
        long created = 0;
        for (Future<Boolean> future : futures) {
            if (future.get()) {
                created++;
            }
        }
        executor.shutdown();

        assertEquals(1, created);
        assertEquals(1, employees.count());
        assertEquals(EmployeeRole.ADMIN, employees.findAll().get(0).getRole());
    }
}