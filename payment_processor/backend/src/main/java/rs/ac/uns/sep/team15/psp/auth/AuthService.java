package rs.ac.uns.sep.team15.psp.auth;

import java.time.Clock;
import java.time.Instant;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.audit.AuditAction;
import rs.ac.uns.sep.team15.psp.audit.AuditService;
import rs.ac.uns.sep.team15.psp.auth.dto.LoginRequest;
import rs.ac.uns.sep.team15.psp.auth.dto.TemporaryPasswordUpdateRequest;
import rs.ac.uns.sep.team15.psp.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.psp.common.exception.UnauthorizedException;
import rs.ac.uns.sep.team15.psp.user.PspRole;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;

@Service
@RequiredArgsConstructor
public class AuthService {

    static final String INVALID_CREDENTIALS = "Invalid email or password";

    private final AuthenticationManager authenticationManager;
    private final LoginAttemptService loginAttempts;
    private final PspUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final AuditService audit;

    public AuthenticatedUser login(LoginRequest request, String ipAddress) {
        try {
            authenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(
                    request.email(), request.password()));
        } catch (AuthenticationException exception) {
            loginAttempts.recordFailure(request.email(), ipAddress);
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }
        return loginAttempts.recordSuccess(request.email(), ipAddress)
                .orElseThrow(() -> new UnauthorizedException(INVALID_CREDENTIALS));
    }

    @Transactional
    public AuthenticatedUser updateTemporaryPassword(AuthenticatedUser principal,
            TemporaryPasswordUpdateRequest request, String ipAddress) {
        if (principal.role() != PspRole.MERCHANT) {
            throw new UnauthorizedException("Merchant account required");
        }

        PspUser user = users.findForUpdateByEmail(PspUser.normalizeEmail(principal.email()))
                .filter(found -> found.getId().equals(principal.id()) && found.getRole() == PspRole.MERCHANT)
                .orElseThrow(() -> new UnauthorizedException("Authenticated user no longer exists"));
        if (!user.isMustChangePassword()) {
            throw new BadRequestException("No temporary password change is pending");
        }

        Instant now = Instant.now(clock);
        if (user.isTemporaryPasswordExpired(now)) {
            throw new UnauthorizedException("Temporary password has expired");
        }
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new UnauthorizedException("Current password is incorrect");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BadRequestException("New password must be different from the current password");
        }

        user.changePassword(passwordEncoder.encode(request.newPassword()), now);
        audit.record(AuditAction.PASSWORD_CHANGED, user.getId(), user.getEmail(), ipAddress);
        return new AuthenticatedUser(user.getId(), user.getEmail(), user.getRole(), false);
    }
}
