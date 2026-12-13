package rs.ac.uns.sep.team15.bank.account.dto;

import java.time.LocalDate;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import rs.ac.uns.sep.team15.bank.customer.model.IdentificationDocumentType;
import rs.ac.uns.sep.team15.bank.customer.validation.JmbgValidator;

public record OpenPersonalAccountRequest(
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @NotBlank @Pattern(regexp = "\\d{13}") String jmbg,
        @NotNull @Past LocalDate dateOfBirth,
        @NotBlank @Size(max = 100) String nationality,
        @NotBlank @Size(max = 100) String country,
        @NotBlank @Size(max = 100) String city,
        @NotBlank @Size(max = 150) String street,
        @NotBlank @Size(max = 32) String streetNumber,
        @NotBlank @Size(max = 20) String postalCode,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Pattern(regexp = "\\+?[0-9][0-9 ()-]{6,28}") String phoneNumber,
        @NotNull IdentificationDocumentType identificationDocumentType,
        @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9 /-]{0,31}") String identificationDocumentNumber,
        @NotNull @Future LocalDate identificationDocumentExpiryDate) {

    @AssertTrue(message = "JMBG is invalid or does not match date of birth")
    public boolean isJmbgCheckDigitValid() {
        return jmbg == null || !jmbg.matches("\\d{13}") || dateOfBirth == null
                || JmbgValidator.matchesDateOfBirth(jmbg, dateOfBirth);
    }

    @Override
    public String toString() {
        return "OpenPersonalAccountRequest[personalData=REDACTED, address=REDACTED, contacts=REDACTED, "
                + "identificationDocument=REDACTED]";
    }
}