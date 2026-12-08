package rs.ac.uns.sep.team15.bank.customer.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record OpenBusinessAccountRequest(
        @NotBlank @Size(max = 255) String businessName,
        @NotBlank @Size(max = 11) String taxId,
        @NotBlank @Email @Size(max = 254) String email) {
}