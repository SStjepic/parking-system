package rs.ac.uns.sep.team15.parkingsystem.zone;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.InternalServerErrorException;

/**
 * ADR 0011: the tariff active at {@code start} (local time) prices the whole order. Pure: no DB, no clock.
 * Knows nothing about initial orders vs extensions; callers check the zone's duration range themselves.
 */
@Component
@RequiredArgsConstructor
public class PricingService {

    static final String WHOLE_HOURS = "Duration must be a whole number of hours";
    static final String FREE = "Parking is free in this zone at this time";

    private final ZoneId zoneId;

    public PriceQuote price(ParkingZone zone, Instant start, int durationMin) {
        if (durationMin <= 0 || durationMin % 60 != 0) {
            throw new BadRequestException(WHOLE_HOURS);
        }
        LocalDateTime local = LocalDateTime.ofInstant(start, zoneId);
        if (!zone.isChargingAt(local)) {
            throw new BadRequestException(FREE);
        }
        List<Tariff> matching = zone.getTariffs().stream().filter(tariff -> tariff.matches(local)).toList();
        if (matching.size() != 1) {
            // Never charge 0 or guess between tariffs: this is broken seed data, not a user error.
            throw new InternalServerErrorException(
                    "Zone " + zone.getId() + ": " + matching.size() + " tariffs match " + local);
        }
        Tariff tariff = matching.getFirst();
        return new PriceQuote(tariff.getPricePerHour().times(durationMin / 60), tariff);
    }
}
