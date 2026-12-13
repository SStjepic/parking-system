package rs.ac.uns.sep.team15.parkingsystem.zone.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record QuoteRequest(@NotNull UUID zoneId, @NotNull @Positive Integer durationMin) {
}
