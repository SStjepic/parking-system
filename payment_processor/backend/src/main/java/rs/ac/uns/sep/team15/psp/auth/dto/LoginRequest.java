package rs.ac.uns.sep.team15.psp.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import rs.ac.uns.sep.team15.psp.auth.MaxUtf8Bytes;
import rs.ac.uns.sep.team15.psp.user.PspUser;

public record LoginRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotEmpty @MaxUtf8Bytes(72) String password) {

    public LoginRequest {
        email = PspUser.normalizeEmail(email);
    }
}
