package rs.ac.uns.sep.team15.parkingsystem.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import rs.ac.uns.sep.team15.parkingsystem.auth.MaxUtf8Bytes;
import rs.ac.uns.sep.team15.parkingsystem.user.User;

public record LoginRequest(
        @NotBlank @Size(max = 254) String email,
        @NotEmpty @MaxUtf8Bytes(72) String password) {

    public LoginRequest {
        email = User.normalizeEmail(email);
    }
}
