package rs.ac.uns.sep.team15.parkingsystem.zone;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.parkingsystem.zone.dto.QuoteRequest;
import rs.ac.uns.sep.team15.parkingsystem.zone.dto.QuoteResponse;
import rs.ac.uns.sep.team15.parkingsystem.zone.dto.TariffResponse;
import rs.ac.uns.sep.team15.parkingsystem.zone.dto.ZoneResponse;

@Service
@RequiredArgsConstructor
public class ZoneService {

    private static final Comparator<Tariff> TARIFF_ORDER = Comparator
            .comparing((Tariff tariff) -> tariff.getDaysOfWeek().iterator().next())
            .thenComparing(Tariff::getTimeFrom)
            .thenComparing(Tariff::getValidFrom, Comparator.nullsFirst(Comparator.naturalOrder()));

    private final ParkingZoneRepository zones;
    private final PricingService pricingService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<ZoneResponse> list() {
        return zones.findByActiveTrueOrderByName().stream().map(ZoneService::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public ZoneResponse get(UUID id) {
        return toResponse(findActive(id));
    }

    /** Computes only, saves nothing. Checkout recomputes the price itself (ADR 0011). */
    @Transactional(readOnly = true)
    public QuoteResponse quote(QuoteRequest request) {
        ParkingZone zone = findActive(request.zoneId());
        zone.requireAllowedDuration(request.durationMin());
        Instant now = Instant.now(clock);
        PriceQuote quote = pricingService.price(zone, now, request.durationMin());
        return new QuoteResponse(zone.getId(), request.durationMin(), quote.price(), quote.tariff().getId(), now);
    }

    private ParkingZone findActive(UUID id) {
        return zones.findByIdAndActiveTrue(id).orElseThrow(() -> new NotFoundException("Zone not found"));
    }

    private static ZoneResponse toResponse(ParkingZone zone) {
        List<TariffResponse> tariffs = zone.getTariffs().stream()
                .sorted(TARIFF_ORDER)
                .map(tariff -> new TariffResponse(tariff.getId(), tariff.getValidFrom(), tariff.getValidTo(),
                        tariff.getDaysOfWeek(), tariff.getTimeFrom(), tariff.getTimeTo(), tariff.getPricePerHour()))
                .toList();
        return new ZoneResponse(zone.getId(), zone.getName(), zone.getType(), zone.getAddress(),
                zone.getMinDurationMin(), zone.getMaxDurationMin(), zone.getChargingFrom(), zone.getChargingTo(),
                zone.getChargingDays(), zone.isExtensionAllowed(), zone.getMaxExtensions(), tariffs);
    }
}
