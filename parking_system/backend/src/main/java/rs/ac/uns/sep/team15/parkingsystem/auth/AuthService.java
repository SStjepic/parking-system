package rs.ac.uns.sep.team15.parkingsystem.auth;

import java.time.Clock;
import java.time.Instant;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.audit.AuditAction;
import rs.ac.uns.sep.team15.parkingsystem.audit.AuditService;
import rs.ac.uns.sep.team15.parkingsystem.auth.dto.LoginRequest;
import rs.ac.uns.sep.team15.parkingsystem.auth.dto.RegisterRequest;
import rs.ac.uns.sep.team15.parkingsystem.auth.dto.UserResponse;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.ConflictException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.UnauthorizedException;
import rs.ac.uns.sep.team15.parkingsystem.user.User;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;

@Service
@RequiredArgsConstructor
public class AuthService {

    // One message for every failure, so a response never reveals whether an account exists or is locked.
    static final String INVALID_CREDENTIALS = "Invalid email or password";

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final LoginAttemptService loginAttempts;
    private final AuditService audit;
    private final Clock clock;

    @Transactional
    public UserResponse register(RegisterRequest request, String ipAddress) {
        User user;
        try {
            user = users.saveAndFlush(new User(request.email(),
                    passwordEncoder.encode(request.password()), Instant.now(clock)));
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("Email is already registered");
        }
        audit.record(AuditAction.REGISTER, user.getId(), user.getEmail(), ipAddress);
        return new UserResponse(user.getId(), user.getEmail());
    }

    // Not transactional: a failed attempt must commit its counter and audit row.
    public AuthenticatedUser login(LoginRequest request, String ipAddress) {
        try {
            authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password()));
        } catch (AuthenticationException e) {
            loginAttempts.recordFailure(request.email(), ipAddress);
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }
        return loginAttempts.recordSuccess(request.email(), ipAddress)
                .orElseThrow(() -> new UnauthorizedException(INVALID_CREDENTIALS));
    }
}
