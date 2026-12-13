package rs.ac.uns.sep.team15.bank.customer.service;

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
import rs.ac.uns.sep.team15.bank.common.exception.ForbiddenException;
import rs.ac.uns.sep.team15.bank.common.exception.UnauthorizedException;
import rs.ac.uns.sep.team15.bank.common.exception.ValidationFailedException;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerPrincipal;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerTokenPhase;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerTokenService;
import rs.ac.uns.sep.team15.bank.customer.security.IssuedCustomerToken;
import rs.ac.uns.sep.team15.bank.employee.service.PasswordHasher;
import rs.ac.uns.sep.team15.bank.employee.service.PasswordPolicy;
import rs.ac.uns.sep.team15.bank.employee.service.PasswordPolicyMessages;

@Service
public class CustomerAuthService {

    private static final String INVALID_CREDENTIALS = "Invalid credentials";

    private record PasswordChange(BankCustomer customer, boolean wrongCurrent, List<String> problems) {
    }

    private final BankCustomerRepository customers;
    private final PasswordHasher hasher;
    private final PasswordPolicy policy;
    private final CustomerTokenService tokens;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final int maxFailedAttempts;
    private final Duration lockDuration;
    private final String dummyHash;

    public CustomerAuthService(BankCustomerRepository customers, PasswordHasher hasher, PasswordPolicy policy,
                               CustomerTokenService tokens, AuditService audit, Clock clock,
                               PlatformTransactionManager transactionManager,
                               @Value("${app.customer.max-failed-attempts}") int maxFailedAttempts,
                               @Value("${app.customer.lock-minutes}") long lockMinutes) {
        if (maxFailedAttempts < 1 || lockMinutes < 1) {
            throw new IllegalStateException("Customer lockout settings must be positive");
        }
        this.customers = customers;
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

    public IssuedCustomerToken login(String rawEmail, String password) {
        String email = normalize(rawEmail);
        Instant now = clock.instant();
        BankCustomer authenticated = tx.execute(status -> attempt(email, password, now));
        if (authenticated == null) {
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }
        return tokens.issue(authenticated, phaseFor(authenticated));
    }

    private BankCustomer attempt(String email, String password, Instant now) {
        Optional<BankCustomer> found = customers.findByEmail(email);
        String hash = found.map(BankCustomer::getPasswordHash).orElse(dummyHash);
        boolean passwordOk = hasher.matches(password, hash);
        if (found.isEmpty()) {
            audit.record(AuditActor.anonymous(), AuditAction.CUSTOMER_LOGIN_FAILED, "unknown");
            return null;
        }
        BankCustomer customer = found.get();
        UUID id = customer.getId();
        boolean usable = customer.isActive() && customer.getCustomerType() == CustomerType.INDIVIDUAL
                && !isLocked(customer, now);
        if (!usable) {
            audit.record(AuditActor.anonymous(), AuditAction.CUSTOMER_LOGIN_FAILED, id.toString());
            return null;
        }
        if (!passwordOk) {
            registerFailure(id, now);
            audit.record(AuditActor.anonymous(), AuditAction.CUSTOMER_LOGIN_FAILED, id.toString());
            return null;
        }
        customers.recordLoginSuccess(id, now);
        audit.record(AuditActor.customer(id.toString()), AuditAction.CUSTOMER_LOGIN_SUCCESS, id.toString());
        return customers.findById(id).orElse(null);
    }

    public IssuedCustomerToken changePassword(CustomerPrincipal principal, String currentPassword,
                                               String newPassword) {
        requirePhase(principal, CustomerTokenPhase.PASSWORD_CHANGE);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        PasswordChange outcome = tx.execute(status -> change(principal.id(), currentPassword, newPassword, now));
        if (outcome.wrongCurrent()) {
            throw new BadRequestException("Current password is incorrect");
        }
        if (!outcome.problems().isEmpty()) {
            throw new ValidationFailedException(
                    Map.of("newPassword", PasswordPolicyMessages.describe(outcome.problems())));
        }
        return tokens.issue(outcome.customer(), phaseFor(outcome.customer()));
    }

    private PasswordChange change(UUID id, String currentPassword, String newPassword, Instant now) {
        BankCustomer customer = customers.findById(id).orElse(null);
        if (customer == null || !customer.isActive() || isLocked(customer, now)) {
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }
        if (!hasher.matches(currentPassword, customer.getPasswordHash())) {
            registerFailure(id, now);
            audit.record(AuditActor.customer(id.toString()), AuditAction.CUSTOMER_LOGIN_FAILED, id.toString());
            return new PasswordChange(null, true, List.of());
        }
        List<String> problems = new ArrayList<>(policy.check(newPassword, customer.getEmail()));
        if (problems.isEmpty() && hasher.matches(newPassword, customer.getPasswordHash())) {
            problems.add("REUSE");
        }
        if (!problems.isEmpty()) {
            return new PasswordChange(null, false, problems);
        }
        customer.setPasswordHash(hasher.hash(newPassword));
        customer.setPasswordChangedAt(now);
        customer.setFailedLoginAttempts(0);
        customer.setLockedUntil(null);
        BankCustomer saved = customers.saveAndFlush(customer);
        audit.record(AuditActor.customer(id.toString()), AuditAction.CUSTOMER_PASSWORD_CHANGED, id.toString());
        return new PasswordChange(saved, false, List.of());
    }

    private void registerFailure(UUID id, Instant now) {
        customers.incrementFailedLoginAttempts(id);
        customers.findById(id).ifPresent(current -> {
            if (current.getFailedLoginAttempts() >= maxFailedAttempts) {
                customers.lockForLogin(id, now.plus(lockDuration));
            }
        });
    }

    private static CustomerTokenPhase phaseFor(BankCustomer customer) {
        if (customer.getPasswordChangedAt() == null) {
            return CustomerTokenPhase.PASSWORD_CHANGE;
        }
        return customer.isMfaEnabled() ? CustomerTokenPhase.MFA_PENDING : CustomerTokenPhase.MFA_SETUP;
    }

    private static void requirePhase(CustomerPrincipal principal, CustomerTokenPhase required) {
        if (principal == null) {
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }
        if (principal.phase() != required) {
            throw new ForbiddenException();
        }
    }

    private static boolean isLocked(BankCustomer customer, Instant now) {
        return customer.getLockedUntil() != null && customer.getLockedUntil().isAfter(now);
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}