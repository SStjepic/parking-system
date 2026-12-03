package rs.ac.uns.sep.team15.bank.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of POST /api/bank/payments */
public record InitPaymentRequest(
        @NotBlank @Size(max = 64) String merchantId,
        @NotBlank @Size(max = 20) String sellerTaxId,
        @NotBlank @Pattern(regexp = "\\d{1,13}(\\.\\d{1,6})?", message = "must be a positive decimal number")
        String amount,
        @NotBlank @Pattern(regexp = "[A-Za-z]{3}", message = "must be an ISO 4217 code")
        String currency,
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,32}", message = "must have 1-32 letters, digits, _ or -")
        String stan,
        @NotBlank String pspTimestamp,
        @NotBlank @Pattern(regexp = "CARD|QR", message = "must be CARD or QR")
        String method,
        @NotBlank @Size(max = 512) String returnUrl) {
}