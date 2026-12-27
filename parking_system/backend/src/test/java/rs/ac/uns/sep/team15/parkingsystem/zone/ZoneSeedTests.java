package rs.ac.uns.sep.team15.parkingsystem.zone;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@SpringBootTest
@ActiveProfiles("test")
class ZoneSeedTests {

    private static final ZoneId BELGRADE = ZoneId.of("Europe/Belgrade");
    private static final LocalDate MONDAY = LocalDate.of(2027, 1, 18);

    @Autowired
    private ParkingZoneRepository zones;

    @Autowired
    private PricingService pricing;

    @Test
    void seedHasFourActiveZones() {
        assertThat(zones.findByActiveTrueOrderByName())
                .extracting(ParkingZone::getName)
                .containsExactly("Crvena zona", "Garaža Centar", "Zelena zona", "Žuta zona");
    }

    @Test
    void everyChargingHourHasExactlyOneTariff() {
        List<ParkingZone> seeded = zones.findByActiveTrueOrderByName();
        int checked = 0;
        for (ParkingZone zone : seeded) {
            for (int day = 0; day < 7; day++) {
                LocalDate date = MONDAY.plusDays(day);
                DayOfWeek dayOfWeek = date.getDayOfWeek();
                if (!zone.getChargingDays().contains(dayOfWeek)) {
                    continue;
                }
                for (LocalTime hour = zone.getChargingFrom(); hour.isBefore(zone.getChargingTo()); hour = hour.plusHours(1)) {
                    for (LocalTime time : List.of(hour, hour.plusMinutes(59))) {
                        LocalDateTime local = date.atTime(time);
                        assertThat(zone.getTariffs().stream().filter(tariff -> tariff.matches(local)))
                                .as("%s at %s", zone.getName(), local)
                                .hasSize(1);
                        assertThatCode(() -> pricing.price(zone, local.atZone(BELGRADE).toInstant(), zone.getMinDurationMin()))
                                .doesNotThrowAnyException();
                        checked++;
                    }
                }
            }
        }
        // Red, Yellow, Green: 6 days x 14 h; Garage: 7 days x 17 h; two instants per hour.
        assertThat(checked).isEqualTo(2 * (3 * 6 * 14 + 7 * 17));
    }
}
