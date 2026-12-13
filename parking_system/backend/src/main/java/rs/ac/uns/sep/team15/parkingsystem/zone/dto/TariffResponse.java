package rs.ac.uns.sep.team15.parkingsystem.zone.dto;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;

public record TariffResponse(UUID id, LocalDate validFrom, LocalDate validTo, Set<DayOfWeek> daysOfWeek,
                             LocalTime timeFrom, LocalTime timeTo, Money pricePerHour) {
}
