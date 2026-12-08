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
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.common.exception.ForbiddenException;
import rs.ac.uns.sep.team15.bank.common.exception.UnauthorizedException;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.employee.dto.MfaSetupResponse;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeStatus;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.employee.security.IssuedToken;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;
import rs.ac.uns.sep.team15.bank.employee.security.TokenService;

@Service
public class EmployeeMfaService {

    private final BankEmployeeRepository employees;
    private final EncryptionService encryption;
    private final TotpService totp;
    private final TokenService tokens;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final int maxFailedAttempts;
    private final Duration lockDuration;

    public EmployeeMfaService(BankEmployeeRepository employees, EncryptionService encryption, TotpService totp,
                              TokenService tokens, AuditService audit, Clock clock,
                              PlatformTransactionManager transactionManager,
                              @Value("${app.employee.max-failed-attempts}") int maxFailedAttempts,
                              @Value("${app.employee.lock-minutes}") long lockMinutes) {
        if (maxFailedAttempts < 1 || lockMinutes < 1) {
            throw new IllegalStateException("Employee lockout settings must be positive");
        }
        this.employees = employees;
        this.encryption = encryption;
        this.totp = totp;
        this.tokens = tokens;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.maxFailedAttempts = maxFailedAttempts;
        this.lockDuration = Duration.ofMinutes(lockMinutes);
    }

    public MfaSetupResponse setup(EmployeePrincipal principal) {
        requirePhase(principal, TokenPhase.MFA_SETUP);
        Instant now = clock.instant();
        MfaSetupResponse response = tx.execute(status -> beginEnrollment(principal.id(), now));
        if (response == null) {
            throw new UnauthorizedException(EmployeeAuthService.INVALID_CREDENTIALS);
        }
        return response;
    }

    public IssuedToken confirm(EmployeePrincipal principal, String code) {
        requirePhase(principal, TokenPhase.MFA_SETUP);
        return fullSession(principal, code, true);
    }

    public IssuedToken verify(EmployeePrincipal principal, String code) {
        requirePhase(principal, TokenPhase.MFA_PENDING);
        return fullSession(principal, code, false);
    }

    private IssuedToken fullSession(EmployeePrincipal principal, String code, boolean enrolling) {
        Instant now = clock.instant();
        BankEmployee employee = tx.execute(status -> checkCode(principal.id(), code, now, enrolling));
        if (employee == null) {
            throw new UnauthorizedException(EmployeeAuthService.INVALID_CREDENTIALS);
        }
        return tokens.issue(employee, TokenPhase.FULL);
    }

    private MfaSetupResponse beginEnrollment(UUID id, Instant now) {
        BankEmployee employee = employees.findById(id).orElse(null);
        if (employee == null || employee.getStatus() != EmployeeStatus.ACTIVE || isLocked(employee, now)) {
            return null;
        }
        if (employee.isMfaEnabled()) {
            throw new ConflictException("MFA is already enabled");
        }
        String secret = totp.newSecret();
        String ciphertext = encryption.encrypt(EncryptionPurpose.EMPLOYEE_TOTP_SECRET, id.toString(), secret);
        if (employees.storeTotpSecret(id, ciphertext) == 0) {
            throw new ConflictException("MFA is already enabled");
        }
        return new MfaSetupResponse(secret, totp.otpauthUri(employee.getEmail(), secret));
    }

    private BankEmployee checkCode(UUID id, String code, Instant now, boolean enrolling) {
        BankEmployee employee = employees.findById(id).orElse(null);
        if (employee == null || employee.getStatus() != EmployeeStatus.ACTIVE || isLocked(employee, now)) {
            return null;
        }
        if (enrolling && employee.isMfaEnabled()) {
            throw new ConflictException("MFA is already enabled");
        }
        if (!enrolling && !employee.isMfaEnabled()) {
            return null;
        }
        String ciphertext = employee.getTotpSecretCiphertext();
        if (ciphertext == null) {
            throw new BadRequestException("MFA setup has not been started");
        }
        String secret = encryption.decrypt(EncryptionPurpose.EMPLOYEE_TOTP_SECRET, id.toString(), ciphertext);
        OptionalLong step = totp.matchingStep(secret, code);
        boolean accepted = step.isPresent() && (enrolling
                ? employees.confirmMfa(id, step.getAsLong(), ciphertext) == 1
                : employees.acceptTotpStep(id, step.getAsLong()) == 1);
        String actor = AuditActor.employee(id.toString());
        if (!accepted) {
            registerFailure(id, now);
            audit.record(actor, AuditAction.EMPLOYEE_MFA_FAILED, id.toString());
            return null;
        }
        audit.record(actor, enrolling ? AuditAction.EMPLOYEE_MFA_ENROLLED : AuditAction.EMPLOYEE_MFA_VERIFIED,
                id.toString());
        return employee;
    }

    private void registerFailure(UUID id, Instant now) {
        employees.incrementMfaFailures(id);
        employees.findById(id).ifPresent(current -> {
            if (current.getMfaFailedAttempts() >= maxFailedAttempts) {
                employees.lockForMfa(id, now.plus(lockDuration));
            }
        });
    }

    private static void requirePhase(EmployeePrincipal principal, TokenPhase required) {
        if (principal == null) {
            throw new UnauthorizedException(EmployeeAuthService.INVALID_CREDENTIALS);
        }
        if (principal.phase() != required) {
            throw new ForbiddenException();
        }
    }

    private static boolean isLocked(BankEmployee employee, Instant now) {
        return employee.getLockedUntil() != null && employee.getLockedUntil().isAfter(now);
    }
}