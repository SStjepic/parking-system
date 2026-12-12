package rs.ac.uns.sep.team15.psp.auth.dto;

import java.util.UUID;

import rs.ac.uns.sep.team15.psp.user.PspRole;

public record UserResponse(UUID id, String email, PspRole role) {
}
