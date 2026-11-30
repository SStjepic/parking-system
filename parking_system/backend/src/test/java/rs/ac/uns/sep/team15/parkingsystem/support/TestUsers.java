package rs.ac.uns.sep.team15.parkingsystem.support;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import rs.ac.uns.sep.team15.parkingsystem.auth.AuthenticatedUser;
import rs.ac.uns.sep.team15.parkingsystem.user.User;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/** Inserts a user (needed for FKs) and logs in as it per request, without BCrypt or a login call. */
public final class TestUsers {

    private static final String DUMMY_HASH = "$2a$10$" + "x".repeat(53);

    private TestUsers() {
    }

    public static TestUser create(UserRepository users) {
        User user = users.save(new User("user-" + UUID.randomUUID() + "@test.rs", DUMMY_HASH, Instant.EPOCH));
        return new TestUser(user.getId(), user.getEmail());
    }

    public record TestUser(UUID id, String email) {

        public RequestPostProcessor login() {
            AuthenticatedUser principal = new AuthenticatedUser(id, email);
            return authentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
        }
    }
}
