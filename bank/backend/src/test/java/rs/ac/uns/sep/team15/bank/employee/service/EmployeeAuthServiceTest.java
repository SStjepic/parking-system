package rs.ac.uns.sep.team15.bank.employee.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;

import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.UnauthorizedException;
import rs.ac.uns.sep.team15.bank.common.exception.ValidationFailedException;
import rs.ac.uns.sep.team15.bank.employee.EmployeeFixtures;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeStatus;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.employee.security.IssuedToken;
import rs.ac.uns.sep.team15.bank.employee.security.ParsedToken;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;
import rs.ac.uns.sep.team15.bank.employee.security.TokenService;

@SpringBootTest
@ActiveProfiles("test")
class EmployeeAuthServiceTest {

    private static final String PASSWORD = EmployeeFixtures.PASSWORD;
    private static final String NEW_PASSWORD = "Another-Strong-Pass-2027";

    private static final class MovableClock extends Clock {
        private volatile Instant now = Instant.now();

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Autowired EmployeeFixtures fixtures;
    @Autowired BankEmployeeRepository employees;
    @Autowired PasswordHasher hasher;
    @Autowired PasswordPolicy policy;
    @Autowired AuditService audit;
    @Autowired AuditEventRepository auditEvents;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired Environment environment;

    private MovableClock clock;
    private TokenService tokens;

    @BeforeEach
    void setUp() {
        fixtures.reset();
        clock = new MovableClock();
        tokens = new TokenService(TokenService.DEV_SECRET, "bank", 10, 30, Clock.systemUTC(), environment);
    }

    private EmployeeAuthService service(int maxAttempts) {
        return new EmployeeAuthService(employees, hasher, policy, tokens, audit, clock, transactionManager,
                maxAttempts, 15);
    }

    private BankEmployee reload(BankEmployee employee) {
        return employees.findById(employee.getId()).orElseThrow();
    }

    private static EmployeePrincipal principal(BankEmployee employee) {
        return new EmployeePrincipal(employee.getId(), employee.getEmail(), employee.getRole(),
                TokenPhase.PASSWORD_CHANGE);
    }

    private void failLogin(EmployeeAuthService service, String email) {
        assertThrows(UnauthorizedException.class, () -> service.login(email, "wrong-password-1"));
    }


    @Test
    void aTemporaryPasswordLeadsToThePasswordChangePhase() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, false);
        IssuedToken issued = service(5).login(employee.getEmail(), PASSWORD);
        assertEquals(TokenPhase.PASSWORD_CHANGE, issued.phase());
        assertEquals(TokenPhase.PASSWORD_CHANGE, tokens.parse(issued.token()).orElseThrow().phase());
    }

    @Test
    void withoutMfaTheNextStepIsToSetItUp() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, false);
        assertEquals(TokenPhase.MFA_SETUP, service(5).login(employee.getEmail(), PASSWORD).phase());
    }

    @Test
    void withMfaTheNextStepIsTheCode() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        assertEquals(TokenPhase.MFA_PENDING, service(5).login(employee.getEmail(), PASSWORD).phase());
    }

    @Test
    void noPasswordAloneEverGivesAFullSession() {
        for (boolean mustChange : new boolean[]{true, false}) {
            for (boolean mfa : new boolean[]{true, false}) {
                BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, mustChange, mfa);
                assertTrue(service(5).login(employee.getEmail(), PASSWORD).phase() != TokenPhase.FULL);
            }
        }
    }

    @Test
    void theEmailIsMatchedIgnoringCaseAndSpaces() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        assertEquals(TokenPhase.MFA_PENDING,
                service(5).login("  " + employee.getEmail().toUpperCase() + " ", PASSWORD).phase());
    }


    @Test
    void everyKindOfFailureGivesTheSameAnswer() {
        BankEmployee active = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        BankEmployee disabled = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        disabled.setStatus(EmployeeStatus.DISABLED);
        employees.saveAndFlush(disabled);
        EmployeeAuthService service = service(5);

        List<UnauthorizedException> failures = List.of(
                assertThrows(UnauthorizedException.class, () -> service.login(active.getEmail(), "wrong-password-1")),
                assertThrows(UnauthorizedException.class, () -> service.login("nobody@bank.example", PASSWORD)),
                assertThrows(UnauthorizedException.class, () -> service.login(disabled.getEmail(), PASSWORD)),
                assertThrows(UnauthorizedException.class, () -> service.login("", PASSWORD)),
                assertThrows(UnauthorizedException.class, () -> service.login(null, null)));

        for (UnauthorizedException failure : failures) {
            assertEquals(EmployeeAuthService.INVALID_CREDENTIALS, failure.getMessage());
        }
    }

    @Test
    void aDisabledAccountIsNeverCounted() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        employee.setStatus(EmployeeStatus.DISABLED);
        employees.saveAndFlush(employee);

        failLogin(service(5), employee.getEmail());

        assertEquals(0, reload(employee).getFailedLoginAttempts());
    }


    @Test
    void theAccountIsLockedAfterTooManyFailuresEvenForTheRightPassword() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        EmployeeAuthService service = service(3);

        for (int i = 0; i < 3; i++) {
            failLogin(service, employee.getEmail());
        }

        BankEmployee locked = reload(employee);
        assertNotNull(locked.getLockedUntil());
        assertTrue(locked.getLockedUntil().isAfter(clock.instant().plus(Duration.ofMinutes(14))));
        assertEquals(0, locked.getFailedLoginAttempts());
        assertThrows(UnauthorizedException.class, () -> service.login(employee.getEmail(), PASSWORD));
    }

    @Test
    void theLockEndsAndASuccessfulSignInClearsTheCounter() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        EmployeeAuthService service = service(3);
        for (int i = 0; i < 3; i++) {
            failLogin(service, employee.getEmail());
        }

        clock.advance(Duration.ofMinutes(16));
        assertEquals(TokenPhase.MFA_PENDING, service.login(employee.getEmail(), PASSWORD).phase());

        BankEmployee after = reload(employee);
        assertEquals(0, after.getFailedLoginAttempts());
        assertNull(after.getLockedUntil());
        assertNotNull(after.getLastLoginAt());
    }

    @Test
    void aSuccessfulSignInStartsTheCountingAgain() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        EmployeeAuthService service = service(3);

        failLogin(service, employee.getEmail());
        failLogin(service, employee.getEmail());
        assertEquals(2, reload(employee).getFailedLoginAttempts());
        service.login(employee.getEmail(), PASSWORD);
        failLogin(service, employee.getEmail());
        failLogin(service, employee.getEmail());

        assertNull(reload(employee).getLockedUntil());
        assertEquals(2, reload(employee).getFailedLoginAttempts());
    }

    @Test
    void parallelFailuresAreAllCounted() throws Exception {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        EmployeeAuthService service = service(100);
        int threads = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(executor.submit(() -> {
                go.await();
                failLogin(service, employee.getEmail());
                return null;
            }));
        }
        go.countDown();
        for (Future<?> future : futures) {
            future.get();
        }
        executor.shutdown();

        assertEquals(threads, reload(employee).getFailedLoginAttempts());
    }


    @Test
    void successAndFailureAreAudited() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        EmployeeAuthService service = service(5);
        failLogin(service, employee.getEmail());
        service.login(employee.getEmail(), PASSWORD);

        var events = auditEvents.findByResourceIdOrderByCreatedAtAsc(employee.getId().toString());
        assertTrue(events.stream().anyMatch(e -> e.getAction() == AuditAction.EMPLOYEE_LOGIN_FAILED));
        assertTrue(events.stream().anyMatch(e -> e.getAction() == AuditAction.EMPLOYEE_LOGIN_SUCCESS
                && e.getActorId().equals("employee:" + employee.getId())));
    }

    @Test
    void aFailureForAnUnknownAddressIsAuditedToo() {
        String email = "ghost-" + UUID.randomUUID() + "@bank.example";
        assertThrows(UnauthorizedException.class, () -> service(5).login(email, PASSWORD));
        assertTrue(auditEvents.findByResourceIdOrderByCreatedAtAsc(email).stream()
                .anyMatch(e -> e.getAction() == AuditAction.EMPLOYEE_LOGIN_FAILED));
    }


    @Test
    void changingThePasswordStoresOnlyTheHashAndMovesToTheNextPhase() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, false);
        EmployeeAuthService service = service(5);

        IssuedToken next = service.changePassword(principal(employee), PASSWORD, NEW_PASSWORD);

        BankEmployee stored = reload(employee);
        assertFalse(stored.isMustChangePassword());
        assertNotNull(stored.getPasswordChangedAt());
        assertTrue(hasher.matches(NEW_PASSWORD, stored.getPasswordHash()));
        assertFalse(hasher.matches(PASSWORD, stored.getPasswordHash()));
        assertFalse(stored.getPasswordHash().contains(NEW_PASSWORD));
        assertEquals(TokenPhase.MFA_SETUP, next.phase());
        assertTrue(auditEvents.findByResourceIdOrderByCreatedAtAsc(employee.getId().toString()).stream()
                .anyMatch(e -> e.getAction() == AuditAction.EMPLOYEE_PASSWORD_CHANGED));
    }

    @Test
    void aTokenIssuedBeforeThePasswordChangeNoLongerMatches() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, false);
        EmployeeAuthService service = service(5);
        ParsedToken before = tokens.parse(service.login(employee.getEmail(), PASSWORD).token()).orElseThrow();

        IssuedToken next = service.changePassword(principal(employee), PASSWORD, NEW_PASSWORD);

        ParsedToken after = tokens.parse(next.token()).orElseThrow();
        assertTrue(before.passwordMarker() != after.passwordMarker());
        assertEquals(TokenService.passwordMarker(reload(employee)), after.passwordMarker());
    }

    @Test
    void anEmployeeWithMfaMovesToTheCodeStepAfterTheChange() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, true);
        assertEquals(TokenPhase.MFA_PENDING,
                service(5).changePassword(principal(employee), PASSWORD, NEW_PASSWORD).phase());
    }

    @Test
    void aWrongCurrentPasswordIsRefusedAndCounted() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, false);

        assertThrows(BadRequestException.class,
                () -> service(5).changePassword(principal(employee), "not-the-password-1", NEW_PASSWORD));

        BankEmployee stored = reload(employee);
        assertEquals(1, stored.getFailedLoginAttempts());
        assertTrue(hasher.matches(PASSWORD, stored.getPasswordHash()));
        assertTrue(stored.isMustChangePassword());
    }

    @Test
    void guessingTheCurrentPasswordLocksTheAccount() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, false);
        EmployeeAuthService service = service(2);
        for (int i = 0; i < 2; i++) {
            assertThrows(BadRequestException.class,
                    () -> service.changePassword(principal(employee), "not-the-password-1", NEW_PASSWORD));
        }
        assertThrows(UnauthorizedException.class,
                () -> service.changePassword(principal(employee), PASSWORD, NEW_PASSWORD));
    }

    @Test
    void aNewPasswordThatBreaksThePolicyIsRefusedWithAReason() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, false);
        EmployeeAuthService service = service(5);

        ValidationFailedException shortOne = assertThrows(ValidationFailedException.class,
                () -> service.changePassword(principal(employee), PASSWORD, "Abc1"));
        assertTrue(shortOne.getErrors().get("newPassword").contains("at least"));

        assertThrows(ValidationFailedException.class,
                () -> service.changePassword(principal(employee), PASSWORD, "NoDigitsInThisOne"));
        assertThrows(ValidationFailedException.class,
                () -> service.changePassword(principal(employee), PASSWORD, null));
        assertTrue(reload(employee).isMustChangePassword());
    }

    @Test
    void theNewPasswordMustDifferFromTheCurrentOne() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, false);
        ValidationFailedException exception = assertThrows(ValidationFailedException.class,
                () -> service(5).changePassword(principal(employee), PASSWORD, PASSWORD));
        assertTrue(exception.getErrors().get("newPassword").contains("differ"));
    }

    @Test
    void aSuccessfulChangeClearsTheFailureCounter() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, false);
        EmployeeAuthService service = service(5);
        assertThrows(BadRequestException.class,
                () -> service.changePassword(principal(employee), "not-the-password-1", NEW_PASSWORD));

        service.changePassword(principal(employee), PASSWORD, NEW_PASSWORD);

        assertEquals(0, reload(employee).getFailedLoginAttempts());
    }

    @Test
    void aDisabledEmployeeCannotChangeThePassword() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, false);
        employee.setStatus(EmployeeStatus.DISABLED);
        employees.saveAndFlush(employee);
        assertThrows(UnauthorizedException.class,
                () -> service(5).changePassword(principal(employee), PASSWORD, NEW_PASSWORD));
    }

    @Test
    void theProfileShowsWhoIsSignedIn() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        var profile = service(5).profile(principal(employee));
        assertEquals(employee.getEmail(), profile.email());
        assertEquals("EMPLOYEE", profile.role());
        assertTrue(profile.mfaEnabled());
    }
}