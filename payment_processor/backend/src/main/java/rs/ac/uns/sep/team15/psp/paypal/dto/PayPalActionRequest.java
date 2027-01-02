package rs.ac.uns.sep.team15.psp.paypal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PayPalActionRequest(
        @NotBlank @Size(max = 36) String orderId) {}
