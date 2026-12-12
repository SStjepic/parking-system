package rs.ac.uns.sep.team15.psp.auth;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.auth.dto.LoginRequest;
import rs.ac.uns.sep.team15.psp.common.exception.UnauthorizedException;

@Service
@RequiredArgsConstructor
public class AuthService {

    static final String INVALID_CREDENTIALS = "Invalid email or password";

    private final AuthenticationManager authenticationManager;
    private final LoginAttemptService loginAttempts;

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
}
