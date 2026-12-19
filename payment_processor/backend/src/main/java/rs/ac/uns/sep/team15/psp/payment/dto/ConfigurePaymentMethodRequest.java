package rs.ac.uns.sep.team15.psp.payment.dto;

import jakarta.validation.constraints.NotNull;

import java.util.Map;

public record ConfigurePaymentMethodRequest(
        @NotNull Map<String, String> config,
        boolean activate) {}

