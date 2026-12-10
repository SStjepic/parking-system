package rs.ac.uns.sep.team15.bank.employee.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.OptionalLong;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.auth.mfa.TotpService;
import rs.ac.uns.sep.team15.bank.common.exception.ForbiddenException;
import rs.ac.uns.sep.team15.bank.common.exception.UnauthorizedException;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeStatus;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;

@Service
public class EmployeeStepUpService {

    private final BankEmployeeRepository employees;
    private final EncryptionService encryption;
    private final TotpService totp;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final int maxFailedAttempts;
    private final Duration lockDuration;

    public EmployeeStepUpService(BankEmployeeRepository employees, EncryptionService encryption, TotpService totp,
                                 AuditService audit, Clock clock, PlatformTransactionManager transactionManager,
                                 @Value("${app.employee.max-failed-attempts}") int maxFailedAttempts,
                                 @Value("${app.employee.lock-minutes}") long lockMinutes) {
        if (maxFailedAttempts < 1 || lockMinutes < 1) {
            throw new IllegalStateException("Employee lockout settings must be positive");
        }
        this.employees = employees;
        this.encryption = encryption;
        this.totp = totp;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.maxFailedAttempts = maxFailedAttempts;
        this.lockDuration = Duration.ofMinutes(lockMinutes);
    }

    public void requireFreshCode(EmployeePrincipal principal, String code) {
        requireFreshCode(principal, code, EmployeeRole.ADMIN);
    }

    public void requireFreshEmployeeCode(EmployeePrincipal principal, String code) {
        if (principal == null) {
            throw new UnauthorizedException(EmployeeAuthService.INVALID_CREDENTIALS);
        }
        if (principal.phase() != TokenPhase.FULL
                || principal.role() != EmployeeRole.ADMIN && principal.role() != EmployeeRole.EMPLOYEE) {
            throw new ForbiddenException();
        }
        requireFreshCode(principal, code, principal.role());
    }

    private void requireFreshCode(EmployeePrincipal principal, String code, EmployeeRole requiredRole) {
        if (principal == null) {
            throw new UnauthorizedException(EmployeeAuthService.INVALID_CREDENTIALS);
        }
        if (principal.role() != requiredRole || principal.phase() != TokenPhase.FULL) {
            throw new ForbiddenException();
        }
        Instant now = clock.instant();
        boolean accepted = Boolean.TRUE.equals(tx.execute(status -> verify(principal.id(), requiredRole, code, now)));
        if (!accepted) {
            throw new ForbiddenException("Step-up authentication failed");
        }
    }

    private boolean verify(UUID id, EmployeeRole requiredRole, String code, Instant now) {
        BankEmployee employee = employees.findById(id).orElse(null);
        if (employee == null || employee.getRole() != requiredRole
                || employee.getStatus() != EmployeeStatus.ACTIVE || isLocked(employee, now)
                || !employee.isMfaEnabled() || employee.getTotpSecretCiphertext() == null) {
            audit.record(AuditActor.employee(id.toString()), AuditAction.EMPLOYEE_STEP_UP_FAILED, id.toString());
            return false;
        }

        String secret = encryption.decrypt(EncryptionPurpose.EMPLOYEE_TOTP_SECRET, id.toString(),
                employee.getTotpSecretCiphertext());
        OptionalLong matchedStep = totp.matchingStep(secret, code);
        boolean accepted = matchedStep.isPresent()
                && employees.acceptTotpStep(id, matchedStep.getAsLong()) == 1;
        if (!accepted) {
            registerFailure(id, now);
            audit.record(AuditActor.employee(id.toString()), AuditAction.EMPLOYEE_STEP_UP_FAILED, id.toString());
            return false;
        }
        return true;
    }

    private void registerFailure(UUID id, Instant now) {
        employees.incrementMfaFailures(id);
        employees.findById(id).ifPresent(current -> {
            if (current.getMfaFailedAttempts() >= maxFailedAttempts) {
                employees.lockForMfa(id, now.plus(lockDuration));
            }
        });
    }

    private static boolean isLocked(BankEmployee employee, Instant now) {
        return employee.getLockedUntil() != null && employee.getLockedUntil().isAfter(now);
    }
}