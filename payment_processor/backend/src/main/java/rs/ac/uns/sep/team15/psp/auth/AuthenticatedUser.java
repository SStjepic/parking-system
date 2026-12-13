package rs.ac.uns.sep.team15.psp.auth;

import java.io.Serializable;
import java.util.UUID;

import rs.ac.uns.sep.team15.psp.user.PspRole;

public record AuthenticatedUser(UUID id, String email, PspRole role, boolean mustChangePassword) implements Serializable {
}
