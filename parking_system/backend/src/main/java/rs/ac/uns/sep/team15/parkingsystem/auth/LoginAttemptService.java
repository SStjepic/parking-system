package rs.ac.uns.sep.team15.parkingsystem.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.parkingsystem.audit.AuditAction;
import rs.ac.uns.sep.team15.parkingsystem.audit.AuditService;
import rs.ac.uns.sep.team15.parkingsystem.user.User;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;

/** Failure counter and lockout. The row lock stops concurrent failures from getting more attempts than allowed. */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    private final UserRepository users;
    private final AuditService audit;
    private final Clock clock;

    @Transactional
    public void recordFailure(String email, String ipAddress) {
        Optional<User> user = users.findForUpdateByEmail(email);
        audit.record(AuditAction.LOGIN_FAILURE, user.map(User::getId).orElse(null), email, ipAddress);
        if (user.isPresent() && user.get().recordFailedLogin(Instant.now(clock))) {
            log.warn("Account locked after repeated failed logins: userId={}", user.get().getId());
            audit.record(AuditAction.ACCOUNT_LOCKED, user.get().getId(), email, ipAddress);
        }
    }

    /** Called after the password matched. Empty if the account is locked. */
    @Transactional
    public Optional<AuthenticatedUser> recordSuccess(String email, String ipAddress) {
        Optional<User> found = users.findForUpdateByEmail(email);
        if (found.isEmpty() || found.get().isLocked(Instant.now(clock))) {
            audit.record(AuditAction.LOGIN_FAILURE, found.map(User::getId).orElse(null), email, ipAddress);
            return Optional.empty();
        }
        User user = found.get();
        user.recordSuccessfulLogin();
        audit.record(AuditAction.LOGIN_SUCCESS, user.getId(), user.getEmail(), ipAddress);
        return Optional.of(new AuthenticatedUser(user.getId(), user.getEmail()));
    }
}
