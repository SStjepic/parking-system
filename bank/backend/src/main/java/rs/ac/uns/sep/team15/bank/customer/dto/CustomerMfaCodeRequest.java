package rs.ac.uns.sep.team15.bank.customer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record CustomerMfaCodeRequest(@NotBlank @Pattern(regexp = "\\d{6}") String code) {

    @Override
    public String toString() {
        return "CustomerMfaCodeRequest[redacted]";
    }
}