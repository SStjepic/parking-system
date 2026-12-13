package rs.ac.uns.sep.team15.psp.user;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.auth.dto.LoginRequest;

@Component
@RequiredArgsConstructor
public class PspAdminBootstrap implements ApplicationRunner {

    private final PspUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final Validator validator;
    private final Clock clock;

    @Value("${psp.bootstrap.admin.email:}")
    private String email;

    @Value("${psp.bootstrap.admin.password:}")
    private String password;

    @Override
    public void run(ApplicationArguments args) {
        boolean noCredentials = email.isBlank() && password.isBlank();
        if (noCredentials) {
            return;
        }
        if (email.isBlank() || password.isBlank()) {
            throw new IllegalStateException("Set PSP_BOOTSTRAP_ADMIN_EMAIL and PSP_BOOTSTRAP_ADMIN_PASSWORD together");
        }
        validateCredentials();
        String normalizedEmail = PspUser.normalizeEmail(email);
        if (users.findByEmail(normalizedEmail).isPresent()) {
            return;
        }
        try {
            users.saveAndFlush(new PspUser(normalizedEmail, passwordEncoder.encode(password), PspRole.SUPER_ADMIN,
                    Instant.now(clock)));
        } catch (DataIntegrityViolationException exception) {
            if (users.findByEmail(normalizedEmail).isEmpty()) {
                throw exception;
            }
        }
    }

    private void validateCredentials() {
        LoginRequest loginRequest = new LoginRequest(email, password);
        Set<ConstraintViolation<LoginRequest>> violations = validator.validate(loginRequest);
        if (!violations.isEmpty()) {
            throw new IllegalStateException("PSP bootstrap email or password is invalid");
        }
        if (password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72
                || password.codePoints().noneMatch(Character::isLetter)
                || password.codePoints().noneMatch(Character::isDigit)) {
            throw new IllegalStateException(
                    "PSP bootstrap password must be 12-72 UTF-8 bytes and contain letters and digits");
        }
    }
}
