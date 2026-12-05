package rs.ac.uns.sep.team15.parkingsystem.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import rs.ac.uns.sep.team15.parkingsystem.auth.MaxUtf8Bytes;
import rs.ac.uns.sep.team15.parkingsystem.user.User;

public record RegisterRequest(
        @NotBlank @Email @Size(max = 254) String email,
        // Consumer account, outside PCI DSS req. 8 (ADR 0014): length only, no composition rules.
        @NotNull
        @Size(min = 8, message = "must be at least 8 characters")
        @MaxUtf8Bytes(72)
        String password) {

    public RegisterRequest {
        email = User.normalizeEmail(email);
    }
}
