package rs.ac.uns.sep.team15.bank.foreign.exchange.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record CurrencyConversionRequest(
        @NotBlank @Pattern(regexp = "\\d{1,13}(\\.\\d{1,6})?", message = "must be a positive decimal number")
        String amount,
        @NotBlank @Pattern(regexp = "[A-Za-z]{3}", message = "must be an ISO 4217 code")
        String currency) {
}