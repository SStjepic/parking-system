package rs.ac.uns.sep.team15.bank.employee.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.model.AuditEvent;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.common.exception.ForbiddenException;
import rs.ac.uns.sep.team15.bank.common.exception.UnauthorizedException;
import rs.ac.uns.sep.team15.bank.employee.EmployeeFixtures;
import rs.ac.uns.sep.team15.bank.employee.dto.MfaSetupResponse;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeStatus;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.employee.security.IssuedToken;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;

@SpringBootTest
@ActiveProfiles("test")
class EmployeeMfaServiceTest {

    @Autowired EmployeeMfaService mfa;
    @Autowired EmployeeFixtures fixtures;
    @Autowired BankEmployeeRepository employees;
    @Autowired AuditEventRepository audits;

    @BeforeEach
    void clean() {
        fixtures.reset();
    }

    private static EmployeePrincipal principal(BankEmployee employee, TokenPhase phase) {
        return new EmployeePrincipal(employee.getId(), employee.getEmail(), employee.getRole(), phase);
    }

    private BankEmployee stored(BankEmployee employee) {
        return employees.findById(employee.getId()).orElseThrow();
    }


    @Test
    void setupStoresAnEncryptedSecretAndKeepsMfaOff() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, false);

        MfaSetupResponse response = mfa.setup(principal(employee, TokenPhase.MFA_SETUP));

        BankEmployee after = stored(employee);
        assertFalse(after.isMfaEnabled());
        assertNotNull(after.getTotpSecretCiphertext());
        assertFalse(after.getTotpSecretCiphertext().contains(response.secret()));
        assertEquals(response.secret(), fixtures.secretOf(employee.getId()));
        assertTrue(response.otpauthUri().contains("secret=" + response.secret()));
    }

    @Test
    void aSecondSetupReplacesTheUnconfirmedSecret() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, false);
        MfaSetupResponse first = mfa.setup(principal(employee, TokenPhase.MFA_SETUP));
        MfaSetupResponse second = mfa.setup(principal(employee, TokenPhase.MFA_SETUP));

        assertNotEquals(first.secret(), second.secret());
        assertEquals(second.secret(), fixtures.secretOf(employee.getId()));
    }

    @Test
    void setupIsRefusedOnceMfaIsOn() {
        BankEmployee employee = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        String before = stored(employee).getTotpSecretCiphertext();

        assertThrows(ConflictException.class, () -> mfa.setup(principal(employee, TokenPhase.MFA_SETUP)));
        assertEquals(before, stored(employee).getTotpSecretCiphertext());
    }


    @Test
    void confirmingWithTheRightCodeTurnsMfaOnAndOpensAFullSession() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, false);
        mfa.setup(principal(employee, TokenPhase.MFA_SETUP));

        IssuedToken token = mfa.confirm(principal(employee, TokenPhase.MFA_SETUP), fixtures.code(employee.getId(), 0));

        assertEquals(TokenPhase.FULL, token.phase());
        BankEmployee after = stored(employee);
        assertTrue(after.isMfaEnabled());
        assertNotNull(after.getLastTotpStep());
        assertEquals(0, after.getMfaFailedAttempts());
    }

    @Test
    void confirmingWithAWrongCodeKeepsMfaOffAndCountsTheFailure() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, false);
        mfa.setup(principal(employee, TokenPhase.MFA_SETUP));

        assertThrows(UnauthorizedException.class,
                () -> mfa.confirm(principal(employee, TokenPhase.MFA_SETUP), fixtures.wrongCode(employee.getId())));

        BankEmployee after = stored(employee);
        assertFalse(after.isMfaEnabled());
        assertEquals(1, after.getMfaFailedAttempts());
    }

    @Test
    void confirmingBeforeSetupIsABadRequest() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, false);

        assertThrows(BadRequestException.class,
                () -> mfa.confirm(principal(employee, TokenPhase.MFA_SETUP), "123456"));
    }

    @Test
    void confirmingAnAlreadyEnrolledAccountIsAConflict() {
        BankEmployee employee = fixtures.enrolled(EmployeeRole.EMPLOYEE);

        assertThrows(ConflictException.class,
                () -> mfa.confirm(principal(employee, TokenPhase.MFA_SETUP), fixtures.code(employee.getId(), 0)));
    }


    @Test
    void verifyingTheRightCodeOpensAFullSession() {
        BankEmployee employee = fixtures.enrolled(EmployeeRole.EMPLOYEE);

        IssuedToken token = mfa.verify(principal(employee, TokenPhase.MFA_PENDING), fixtures.code(employee.getId(), 0));

        assertEquals(TokenPhase.FULL, token.phase());
        assertNotNull(stored(employee).getLastTotpStep());
    }

    @Test
    void aCodeCannotBeUsedTwice() {
        BankEmployee employee = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        String code = fixtures.code(employee.getId(), 0);
        mfa.verify(principal(employee, TokenPhase.MFA_PENDING), code);

        assertThrows(UnauthorizedException.class,
                () -> mfa.verify(principal(employee, TokenPhase.MFA_PENDING), code));
    }

    @Test
    void anEarlierCodeIsRefusedAfterALaterOneWasAccepted() {
        BankEmployee employee = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        mfa.verify(principal(employee, TokenPhase.MFA_PENDING), fixtures.code(employee.getId(), 1));

        assertThrows(UnauthorizedException.class,
                () -> mfa.verify(principal(employee, TokenPhase.MFA_PENDING), fixtures.code(employee.getId(), 0)));
    }

    @Test
    void aLaterCodeIsAcceptedAfterAnEarlierOne() {
        BankEmployee employee = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        mfa.verify(principal(employee, TokenPhase.MFA_PENDING), fixtures.code(employee.getId(), 0));

        IssuedToken token = mfa.verify(principal(employee, TokenPhase.MFA_PENDING), fixtures.code(employee.getId(), 1));

        assertEquals(TokenPhase.FULL, token.phase());
    }

    @Test
    void verifyingWithoutMfaEnabledIsRefused() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, false);

        assertThrows(UnauthorizedException.class,
                () -> mfa.verify(principal(employee, TokenPhase.MFA_PENDING), "123456"));
    }


    @Test
    void fiveWrongCodesLockTheAccountEvenAgainstTheRightCode() {
        BankEmployee employee = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        String wrong = fixtures.wrongCode(employee.getId());
        for (int i = 0; i < 5; i++) {
            assertThrows(UnauthorizedException.class,
                    () -> mfa.verify(principal(employee, TokenPhase.MFA_PENDING), wrong));
        }

        BankEmployee after = stored(employee);
        assertNotNull(after.getLockedUntil());
        assertTrue(after.getLockedUntil().isAfter(Instant.now()));
        assertEquals(0, after.getMfaFailedAttempts());
        assertThrows(UnauthorizedException.class,
                () -> mfa.verify(principal(employee, TokenPhase.MFA_PENDING), fixtures.code(employee.getId(), 0)));
    }

    @Test
    void aSuccessfulCodeResetsTheFailureCount() {
        BankEmployee employee = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        String wrong = fixtures.wrongCode(employee.getId());
        for (int i = 0; i < 3; i++) {
            assertThrows(UnauthorizedException.class,
                    () -> mfa.verify(principal(employee, TokenPhase.MFA_PENDING), wrong));
        }
        assertEquals(3, stored(employee).getMfaFailedAttempts());

        mfa.verify(principal(employee, TokenPhase.MFA_PENDING), fixtures.code(employee.getId(), 0));

        assertEquals(0, stored(employee).getMfaFailedAttempts());
        assertNull(stored(employee).getLockedUntil());
    }


    @Test
    void everyOperationRefusesTheWrongPhase() {
        BankEmployee employee = fixtures.enrolled(EmployeeRole.EMPLOYEE);

        assertThrows(ForbiddenException.class, () -> mfa.setup(principal(employee, TokenPhase.MFA_PENDING)));
        assertThrows(ForbiddenException.class, () -> mfa.confirm(principal(employee, TokenPhase.MFA_PENDING), "123456"));
        assertThrows(ForbiddenException.class, () -> mfa.verify(principal(employee, TokenPhase.MFA_SETUP), "123456"));
        assertThrows(ForbiddenException.class, () -> mfa.verify(principal(employee, TokenPhase.FULL), "123456"));
        assertThrows(UnauthorizedException.class, () -> mfa.verify(null, "123456"));
    }

    @Test
    void aDisabledAccountCannotVerify() {
        BankEmployee employee = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        employee.setStatus(EmployeeStatus.DISABLED);
        employees.saveAndFlush(employee);

        assertThrows(UnauthorizedException.class,
                () -> mfa.verify(principal(employee, TokenPhase.MFA_PENDING), fixtures.code(employee.getId(), 0)));
    }


    @Test
    void failuresAndEnrolmentAreRecordedInTheAuditTrail() {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, false);
        mfa.setup(principal(employee, TokenPhase.MFA_SETUP));
        assertThrows(UnauthorizedException.class,
                () -> mfa.confirm(principal(employee, TokenPhase.MFA_SETUP), fixtures.wrongCode(employee.getId())));
        mfa.confirm(principal(employee, TokenPhase.MFA_SETUP), fixtures.code(employee.getId(), 0));
        mfa.verify(principal(employee, TokenPhase.MFA_PENDING), fixtures.code(employee.getId(), 1));

        List<AuditAction> actions = audits.findByResourceIdOrderByCreatedAtAsc(employee.getId().toString())
                .stream().map(AuditEvent::getAction).toList();
        assertEquals(List.of(AuditAction.EMPLOYEE_MFA_FAILED, AuditAction.EMPLOYEE_MFA_ENROLLED,
                AuditAction.EMPLOYEE_MFA_VERIFIED), actions);
    }
}