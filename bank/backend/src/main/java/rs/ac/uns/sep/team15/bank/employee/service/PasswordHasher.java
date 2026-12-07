package rs.ac.uns.sep.team15.bank.employee.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class PasswordHasher {

    private final BCryptPasswordEncoder encoder;

    public PasswordHasher(@Value("${app.employee.bcrypt-strength}") int strength) {
        if (strength < 4 || strength > 15) {
            throw new IllegalStateException("app.employee.bcrypt-strength must be between 4 and 15");
        }
        this.encoder = new BCryptPasswordEncoder(strength);
    }

    public String hash(String rawPassword) {
        if (rawPassword == null || rawPassword.isEmpty()) {
            throw new IllegalArgumentException("Password must not be empty");
        }
        return encoder.encode(rawPassword);
    }

    public boolean matches(String rawPassword, String hash) {
        if (rawPassword == null || hash == null || hash.isEmpty()) {
            return false;
        }
        return encoder.matches(rawPassword, hash);
    }
}