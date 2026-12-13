package rs.ac.uns.sep.team15.bank.employee.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.bank.common.exception.UnauthorizedException;
import rs.ac.uns.sep.team15.bank.common.exception.ValidationFailedException;
import rs.ac.uns.sep.team15.bank.employee.dto.EmployeeProfile;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeStatus;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.employee.security.IssuedToken;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;
import rs.ac.uns.sep.team15.bank.employee.security.TokenService;


@Service
public class EmployeeAuthService {

    public static final String INVALID_CREDENTIALS = "Invalid credentials";

    private record PasswordChange(BankEmployee employee, boolean wrongCurrent, List<String> problems) {
    }

    private final BankEmployeeRepository employees;
    private final PasswordHasher hasher;
    private final PasswordPolicy policy;
    private final TokenService tokens;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final int maxFailedAttempts;
    private final Duration lockDuration;
    private final String dummyHash;

    public EmployeeAuthService(BankEmployeeRepository employees, PasswordHasher hasher, PasswordPolicy policy,
                               TokenService tokens, AuditService audit, Clock clock,
                               PlatformTransactionManager transactionManager,
                               @Value("${app.employee.max-failed-attempts}") int maxFailedAttempts,
                               @Value("${app.employee.lock-minutes}") long lockMinutes) {
        if (maxFailedAttempts < 1 || lockMinutes < 1) {
            throw new IllegalStateException("Employee lockout settings must be positive");
        }
        this.employees = employees;
        this.hasher = hasher;
        this.policy = policy;
        this.tokens = tokens;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.maxFailedAttempts = maxFailedAttempts;
        this.lockDuration = Duration.ofMinutes(lockMinutes);
        this.dummyHash = hasher.hash("timing-equalizer-" + UUID.randomUUID());
    }

    public IssuedToken login(String rawEmail, String password) {
        String email = normalize(rawEmail);
        Instant now = clock.instant();
        BankEmployee authenticated = tx.execute(status -> attempt(email, password, now));
        if (authenticated == null) {
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }
        return tokens.issue(authenticated, phaseFor(authenticated));
    }

    private BankEmployee attempt(String email, String password, Instant now) {
        Optional<BankEmployee> found = employees.findByEmail(email);
        // Exactly one password comparison on every path.
        boolean passwordOk = hasher.matches(password, found.map(BankEmployee::getPasswordHash).orElse(dummyHash));
        if (found.isEmpty()) {
            audit.record(AuditActor.anonymous(), AuditAction.EMPLOYEE_LOGIN_FAILED, email);
            return null;
        }
        BankEmployee employee = found.get();
        UUID id = employee.getId();
        boolean usable = employee.getStatus() == EmployeeStatus.ACTIVE && !isLocked(employee, now);
        if (!usable) {
            audit.record(AuditActor.anonymous(), AuditAction.EMPLOYEE_LOGIN_FAILED, id.toString());
            return null;
        }
        if (!passwordOk) {
            registerFailure(id, now);
            audit.record(AuditActor.anonymous(), AuditAction.EMPLOYEE_LOGIN_FAILED, id.toString());
            return null;
        }
        employees.recordSuccess(id, now);
        audit.record(AuditActor.employee(id.toString()), AuditAction.EMPLOYEE_LOGIN_SUCCESS, id.toString());
        return employee;
    }

    public IssuedToken changePassword(EmployeePrincipal principal, String currentPassword, String newPassword) {
        if (principal == null) {
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        PasswordChange outcome = tx.execute(status -> change(principal.id(), currentPassword, newPassword, now));
        if (outcome.wrongCurrent()) {
            throw new BadRequestException("Current password is incorrect");
        }
        if (!outcome.problems().isEmpty()) {
            throw new ValidationFailedException(
                    Map.of("newPassword", PasswordPolicyMessages.describe(outcome.problems())));
        }
        return tokens.issue(outcome.employee(), phaseFor(outcome.employee()));
    }

    private PasswordChange change(UUID id, String currentPassword, String newPassword, Instant now) {
        BankEmployee employee = employees.findById(id).orElse(null);
        if (employee == null || employee.getStatus() != EmployeeStatus.ACTIVE || isLocked(employee, now)) {
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }
        if (!hasher.matches(currentPassword, employee.getPasswordHash())) {
            registerFailure(id, now);
            audit.record(AuditActor.employee(id.toString()), AuditAction.EMPLOYEE_LOGIN_FAILED, id.toString());
            return new PasswordChange(null, true, List.of());
        }
        List<String> problems = new ArrayList<>(policy.check(newPassword, employee.getEmail()));
        if (problems.isEmpty() && hasher.matches(newPassword, employee.getPasswordHash())) {
            problems.add("REUSE");
        }
        if (!problems.isEmpty()) {
            return new PasswordChange(null, false, problems);
        }
        employee.setPasswordHash(hasher.hash(newPassword));
        employee.setMustChangePassword(false);
        employee.setPasswordChangedAt(now);
        employee.setFailedLoginAttempts(0);
        employee.setLockedUntil(null);
        BankEmployee saved = employees.saveAndFlush(employee);
        audit.record(AuditActor.employee(id.toString()), AuditAction.EMPLOYEE_PASSWORD_CHANGED, id.toString());
        return new PasswordChange(saved, false, List.of());
    }

    public EmployeeProfile profile(EmployeePrincipal principal) {
        BankEmployee employee = employees.findById(principal.id())
                .orElseThrow(() -> new NotFoundException("Employee not found"));
        return new EmployeeProfile(employee.getEmail(), employee.getFullName(), employee.getRole().name(),
                employee.isMfaEnabled());
    }

    private void registerFailure(UUID id, Instant now) {
        employees.incrementFailedAttempts(id);
        employees.findById(id).ifPresent(current -> {
            if (current.getFailedLoginAttempts() >= maxFailedAttempts) {
                employees.lock(id, now.plus(lockDuration));
            }
        });
    }

    private static boolean isLocked(BankEmployee employee, Instant now) {
        return employee.getLockedUntil() != null && employee.getLockedUntil().isAfter(now);
    }

    private static TokenPhase phaseFor(BankEmployee employee) {
        if (employee.isMustChangePassword()) {
            return TokenPhase.PASSWORD_CHANGE;
        }
        return employee.isMfaEnabled() ? TokenPhase.MFA_PENDING : TokenPhase.MFA_SETUP;
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}