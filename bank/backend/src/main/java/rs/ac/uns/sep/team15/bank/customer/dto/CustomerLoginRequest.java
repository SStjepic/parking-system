package rs.ac.uns.sep.team15.bank.customer.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CustomerLoginRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(max = 200) String password) {

    @Override
    public String toString() {
        return "CustomerLoginRequest[redacted]";
    }
}