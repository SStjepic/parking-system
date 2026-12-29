package rs.ac.uns.sep.team15.parkingsystem.session.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import rs.ac.uns.sep.team15.parkingsystem.common.Money;

public record ExtensionRequest(
        @NotNull @Positive Integer durationMin,
        @NotNull Money expectedPrice,
        @NotNull UUID idempotencyKey
) {
}