package rs.ac.uns.sep.team15.psp.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import rs.ac.uns.sep.team15.psp.auth.MaxUtf8Bytes;
import rs.ac.uns.sep.team15.psp.auth.MinUtf8Bytes;

public record TemporaryPasswordUpdateRequest(
        @NotEmpty @MaxUtf8Bytes(72) String currentPassword,
        @NotBlank @MinUtf8Bytes(12) @MaxUtf8Bytes(72)
        @Pattern(regexp = "(?s)^(?=.*[A-Za-z])(?=.*[0-9]).+$",
                message = "must include at least one letter and one number") String newPassword) {
}
