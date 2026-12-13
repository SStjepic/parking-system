package rs.ac.uns.sep.team15.bank.employee.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record MfaCodeRequest(@NotBlank @Pattern(regexp = "\\d{6}") String code) {

    @Override
    public String toString() {
        return "MfaCodeRequest[redacted]";
    }
}