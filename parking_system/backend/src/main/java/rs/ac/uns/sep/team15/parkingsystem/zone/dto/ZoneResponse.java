package rs.ac.uns.sep.team15.parkingsystem.zone.dto;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import rs.ac.uns.sep.team15.parkingsystem.zone.ZoneType;

/** Times are local Belgrade wall-clock rules (ADR 0012), not instants. */
public record ZoneResponse(UUID id, String name, ZoneType type, String address,
                           int minDurationMin, int maxDurationMin,
                           LocalTime chargingFrom, LocalTime chargingTo, Set<DayOfWeek> chargingDays,
                           boolean extensionAllowed, int maxExtensions, List<TariffResponse> tariffs) {
}
