package rs.ac.uns.sep.team15.psp.transactions.dto;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** Body of POST /api/merchant/transactions (Parking -> PSP contract). */
public record InitTransactionRequest(
        @NotBlank
        @Pattern(regexp = "^[A-Za-z0-9_-]{1,64}$", message = "Must be 1-64 characters from [A-Za-z0-9_-]")
        String merchantOrderId,

        // Accepts both a JSON number and a decimal string.
        @NotNull @Positive
        BigDecimal amount,

        @NotBlank
        @Pattern(regexp = "^[A-Z]{3}$", message = "Must be an uppercase ISO 4217 code")
        String currency,

        @NotNull
        Instant merchantTimestamp) {}