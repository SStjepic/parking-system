package rs.ac.uns.sep.team15.psp.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.audit.AuditAction;
import rs.ac.uns.sep.team15.psp.audit.AuditService;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;

@Slf4j
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    private final PspUserRepository users;
    private final AuditService audit;
    private final Clock clock;

    @Transactional
    public void recordFailure(String email, String ipAddress) {
        Optional<PspUser> found = users.findForUpdateByEmail(email);
        audit.record(AuditAction.LOGIN_FAILURE, found.map(PspUser::getId).orElse(null), email, ipAddress);
        if (found.isPresent() && found.get().recordFailedLogin(Instant.now(clock))) {
            log.warn("PSP account locked after repeated failed logins: userId={}", found.get().getId());
            audit.record(AuditAction.ACCOUNT_LOCKED, found.get().getId(), email, ipAddress);
        }
    }

    @Transactional
    public Optional<AuthenticatedUser> recordSuccess(String email, String ipAddress) {
        Optional<PspUser> found = users.findForUpdateByEmail(email);
        Instant now = Instant.now(clock);
        if (found.isEmpty() || found.get().isLocked(now) || found.get().isTemporaryPasswordExpired(now)) {
            audit.record(AuditAction.LOGIN_FAILURE, found.map(PspUser::getId).orElse(null), email, ipAddress);
            return Optional.empty();
        }

        PspUser user = found.get();
        user.recordSuccessfulLogin();
        audit.record(AuditAction.LOGIN_SUCCESS, user.getId(), user.getEmail(), ipAddress);
        return Optional.of(new AuthenticatedUser(user.getId(), user.getEmail(), user.getRole(),
                user.isMustChangePassword()));
    }
}
