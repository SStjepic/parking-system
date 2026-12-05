package rs.ac.uns.sep.team15.parkingsystem.auth;

import java.io.Serializable;
import java.util.UUID;

/** The principal stored in the session. Use it with {@code @AuthenticationPrincipal}. Never holds the password hash. */
public record AuthenticatedUser(UUID id, String email) implements Serializable {
}
