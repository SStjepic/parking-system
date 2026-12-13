package rs.ac.uns.sep.team15.bank.customer.service;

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
import rs.ac.uns.sep.team15.bank.customer.dto.CustomerMfaSetupResponse;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerPrincipal;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerTokenPhase;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerTokenService;
import rs.ac.uns.sep.team15.bank.customer.security.IssuedCustomerToken;

@Service
public class CustomerMfaService {

    private static final String INVALID_CREDENTIALS = "Invalid credentials";

    private final BankCustomerRepository customers;
    private final EncryptionService encryption;
    private final TotpService totp;
    private final CustomerTokenService tokens;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final int maxFailedAttempts;
    private final Duration lockDuration;

    public CustomerMfaService(BankCustomerRepository customers, EncryptionService encryption, TotpService totp,
                              CustomerTokenService tokens, AuditService audit, Clock clock,
                              PlatformTransactionManager transactionManager,
                              @Value("${app.customer.max-failed-attempts}") int maxFailedAttempts,
                              @Value("${app.customer.lock-minutes}") long lockMinutes) {
        if (maxFailedAttempts < 1 || lockMinutes < 1) {
            throw new IllegalStateException("Customer MFA lockout settings must be positive");
        }
        this.customers = customers;
        this.encryption = encryption;
        this.totp = totp;
        this.tokens = tokens;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.maxFailedAttempts = maxFailedAttempts;
        this.lockDuration = Duration.ofMinutes(lockMinutes);
    }

    public CustomerMfaSetupResponse setup(CustomerPrincipal principal) {
        requirePhase(principal, CustomerTokenPhase.MFA_SETUP);
        Instant now = clock.instant();
        CustomerMfaSetupResponse response = tx.execute(status -> beginEnrollment(principal.id(), now));
        if (response == null) {
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }
        return response;
    }

    public IssuedCustomerToken confirm(CustomerPrincipal principal, String code) {
        requirePhase(principal, CustomerTokenPhase.MFA_SETUP);
        return fullSession(principal, code, true);
    }

    public IssuedCustomerToken verify(CustomerPrincipal principal, String code) {
        requirePhase(principal, CustomerTokenPhase.MFA_PENDING);
        return fullSession(principal, code, false);
    }

    private IssuedCustomerToken fullSession(CustomerPrincipal principal, String code, boolean enrolling) {
        Instant now = clock.instant();
        BankCustomer customer = tx.execute(status -> checkCode(principal.id(), code, now, enrolling));
        if (customer == null) {
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }
        return tokens.issue(customer, CustomerTokenPhase.FULL);
    }

    private CustomerMfaSetupResponse beginEnrollment(UUID id, Instant now) {
        BankCustomer customer = customers.findById(id).orElse(null);
        if (customer == null || !customer.isActive() || isLocked(customer, now)) {
            return null;
        }
        if (customer.isMfaEnabled()) {
            throw new ConflictException("MFA is already enabled");
        }
        String secret = totp.newSecret();
        String ciphertext = encryption.encrypt(EncryptionPurpose.CUSTOMER_TOTP_SECRET, id.toString(), secret);
        if (customers.storeTotpSecret(id, ciphertext) == 0) {
            throw new ConflictException("MFA is already enabled");
        }
        return new CustomerMfaSetupResponse(secret, totp.otpauthUri(customer.getEmail(), secret));
    }

    private BankCustomer checkCode(UUID id, String code, Instant now, boolean enrolling) {
        BankCustomer customer = customers.findById(id).orElse(null);
        if (customer == null || !customer.isActive() || isLocked(customer, now)) {
            return null;
        }
        if (enrolling && customer.isMfaEnabled()) {
            throw new ConflictException("MFA is already enabled");
        }
        if (!enrolling && !customer.isMfaEnabled()) {
            return null;
        }
        String ciphertext = customer.getTotpSecretCiphertext();
        if (ciphertext == null) {
            throw new BadRequestException("MFA setup has not been started");
        }
        String secret = encryption.decrypt(EncryptionPurpose.CUSTOMER_TOTP_SECRET, id.toString(), ciphertext);
        OptionalLong step = totp.matchingStep(secret, code);
        boolean accepted = step.isPresent() && (enrolling
                ? customers.confirmMfa(id, step.getAsLong(), ciphertext) == 1
                : customers.acceptTotpStep(id, step.getAsLong()) == 1);
        String actor = AuditActor.customer(id.toString());
        if (!accepted) {
            registerFailure(id, now);
            audit.record(actor, AuditAction.CUSTOMER_MFA_FAILED, id.toString());
            return null;
        }
        audit.record(actor, enrolling ? AuditAction.CUSTOMER_MFA_ENROLLED : AuditAction.CUSTOMER_MFA_VERIFIED,
                id.toString());
        return customers.findById(id).orElse(null);
    }

    private void registerFailure(UUID id, Instant now) {
        customers.incrementMfaFailedAttempts(id);
        customers.findById(id).ifPresent(current -> {
            if (current.getMfaFailedAttempts() >= maxFailedAttempts) {
                customers.lockForMfa(id, now.plus(lockDuration));
            }
        });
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
}