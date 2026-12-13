package rs.ac.uns.sep.team15.parkingsystem.zone.dto;

import java.time.Instant;
import java.util.UUID;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;

public record QuoteResponse(UUID zoneId, int durationMin, Money price, UUID tariffId, Instant startsAt) {
}
