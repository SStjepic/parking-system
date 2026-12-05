package rs.ac.uns.sep.team15.parkingsystem.zone;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.InternalServerErrorException;

import static java.time.DayOfWeek.FRIDAY;
import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PricingServiceTests {

    private static final Set<DayOfWeek> MON_SAT = EnumSet.range(MONDAY, SATURDAY);
    // 2027-01-18 is a Monday in winter time (UTC+1).
    private static final Instant MON_10_00 = Instant.parse("2027-01-18T09:00:00Z");

    private final PricingService pricing = new PricingService(ZoneId.of("Europe/Belgrade"));

    private ParkingZone green;
    private Tariff greenDay;
    private Tariff greenEvening;
    private ParkingZone garage;
    private Tariff garageWeekday;
    private Tariff garageWeekend;

    @BeforeEach
    void setUp() {
        green = zone(time(7), time(21), MON_SAT);
        greenDay = green.addTariff(null, null, MON_SAT, time(7), time(18), rsd("100.00"));
        greenEvening = green.addTariff(null, null, MON_SAT, time(18), time(21), rsd("70.00"));

        garage = new ParkingZone("Garage", ZoneType.LOCATION, "Address 1", true, 60, 720,
                time(6), time(23), EnumSet.allOf(DayOfWeek.class), true, 3);
        garageWeekday = garage.addTariff(null, null, EnumSet.range(MONDAY, FRIDAY), time(6), time(23), rsd("90.00"));
        garageWeekend = garage.addTariff(null, null, EnumSet.of(SATURDAY, SUNDAY), time(6), time(23), rsd("60.00"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -60, 30, 90, 61})
    void rejectsDurationThatIsNotWholeHours(int durationMin) {
        assertThatThrownBy(() -> pricing.price(green, MON_10_00, durationMin))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(PricingService.WHOLE_HOURS);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "2027-01-17T09:00:00Z", // Sunday 10:00, not a charging day
            "2027-01-18T05:59:00Z", // Monday 06:59
            "2027-01-18T20:00:00Z", // Monday 21:00 exactly, the end is exclusive
            "2027-01-18T22:30:00Z", // Monday 23:30
    })
    void rejectsStartOutsideChargingHours(String start) {
        assertThatThrownBy(() -> pricing.price(green, Instant.parse(start), 60))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(PricingService.FREE);
    }

    @Test
    void chargesFromChargingStartUntilJustBeforeItsEnd() {
        assertThat(pricing.price(green, Instant.parse("2027-01-18T06:00:00Z"), 60).tariff()).isSameAs(greenDay);
        assertThat(pricing.price(green, Instant.parse("2027-01-18T19:59:00Z"), 60).tariff()).isSameAs(greenEvening);
    }

    @Test
    void failsWhenNoTariffMatches() {
        ParkingZone zone = zone(time(7), time(21), MON_SAT);
        zone.addTariff(null, null, MON_SAT, time(7), time(18), rsd("100.00"));

        assertThatThrownBy(() -> pricing.price(zone, Instant.parse("2027-01-18T18:00:00Z"), 60))
                .isInstanceOf(InternalServerErrorException.class)
                .hasMessageContaining("0 tariffs match");
    }

    @Test
    void failsWhenTariffsOverlap() {
        ParkingZone zone = zone(time(7), time(21), MON_SAT);
        zone.addTariff(null, null, MON_SAT, time(7), time(18), rsd("100.00"));
        zone.addTariff(null, null, EnumSet.of(MONDAY), time(9), time(12), rsd("80.00"));

        assertThatThrownBy(() -> pricing.price(zone, MON_10_00, 60))
                .isInstanceOf(InternalServerErrorException.class)
                .hasMessageContaining("2 tariffs match");
    }

    @Test
    void respectsInclusiveTariffValidityDates() {
        LocalDate monday = LocalDate.of(2027, 1, 18);
        ParkingZone zone = zone(time(7), time(21), MON_SAT);
        zone.addTariff(null, monday.minusDays(1), MON_SAT, time(7), time(21), rsd("100.00"));
        Tariff today = zone.addTariff(monday, monday, MON_SAT, time(7), time(21), rsd("120.00"));
        zone.addTariff(monday.plusDays(1), null, MON_SAT, time(7), time(21), rsd("140.00"));

        PriceQuote quote = pricing.price(zone, MON_10_00, 60);

        assertThat(quote.tariff()).isSameAs(today);
        assertThat(quote.price()).isEqualTo(rsd("120.00"));
    }

    @Test
    void priceIsPricePerHourTimesHours() {
        PriceQuote quote = pricing.price(garage, MON_10_00, 720);

        assertThat(quote.tariff()).isSameAs(garageWeekday);
        assertThat(quote.price().amount()).isEqualTo(new BigDecimal("1080.00"));
        assertThat(quote.price().currency()).isEqualTo("RSD");
    }

    @Test
    void tariffAtStartPricesWholeOrder() {
        PriceQuote beforeBoundary = pricing.price(green, Instant.parse("2027-01-18T16:59:00Z"), 180);
        assertThat(beforeBoundary.tariff()).isSameAs(greenDay);
        assertThat(beforeBoundary.price()).isEqualTo(rsd("300.00"));

        PriceQuote atBoundary = pricing.price(green, Instant.parse("2027-01-18T17:00:00Z"), 180);
        assertThat(atBoundary.tariff()).isSameAs(greenEvening);
        assertThat(atBoundary.price()).isEqualTo(rsd("210.00"));
    }

    // Hardcoded UTC instants, so the test doesn't reuse the zone rules of the code under test.
    @Test
    void selectsTariffByLocalTimeAcrossDst() {
        assertThat(pricing.price(green, Instant.parse("2027-03-27T16:00:00Z"), 60).tariff()) // Sat 17:00 CET
                .isSameAs(greenDay);
        assertThat(pricing.price(green, Instant.parse("2027-03-29T16:00:00Z"), 60).tariff()) // Mon 18:00 CEST
                .isSameAs(greenEvening);
        assertThat(pricing.price(green, Instant.parse("2027-10-30T15:59:00Z"), 60).tariff()) // Sat 17:59 CEST
                .isSameAs(greenDay);
        assertThat(pricing.price(green, Instant.parse("2027-10-30T17:00:00Z"), 60).tariff()) // Sat 19:00 CEST
                .isSameAs(greenEvening);
        assertThat(pricing.price(green, Instant.parse("2027-11-01T17:00:00Z"), 60).tariff()) // Mon 18:00 CET
                .isSameAs(greenEvening);
    }

    @Test
    void switchDaysAreSundaysAndUseLocalTime() {
        // Green doesn't charge on Sundays.
        assertThatThrownBy(() -> pricing.price(green, Instant.parse("2027-03-28T16:00:00Z"), 60))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> pricing.price(green, Instant.parse("2027-10-31T17:00:00Z"), 60))
                .isInstanceOf(BadRequestException.class);

        assertThat(pricing.price(garage, Instant.parse("2027-03-28T16:00:00Z"), 60).tariff()) // Sun 18:00 CEST
                .isSameAs(garageWeekend);
        assertThat(pricing.price(garage, Instant.parse("2027-03-28T04:00:00Z"), 60).tariff()) // Sun 06:00 CEST
                .isSameAs(garageWeekend);
        assertThatThrownBy(() -> pricing.price(garage, Instant.parse("2027-03-28T03:59:00Z"), 60)) // 05:59 CEST
                .isInstanceOf(BadRequestException.class);
        assertThat(pricing.price(garage, Instant.parse("2027-10-31T05:00:00Z"), 60).tariff()) // Sun 06:00 CET
                .isSameAs(garageWeekend);
        assertThatThrownBy(() -> pricing.price(garage, Instant.parse("2027-10-31T04:59:00Z"), 60)) // 05:59 CET
                .isInstanceOf(BadRequestException.class);
    }

    private static ParkingZone zone(LocalTime from, LocalTime to, Set<DayOfWeek> days) {
        return new ParkingZone("Zone", ZoneType.ZONE, null, true, 60, 180, from, to, days, true, 2);
    }

    private static LocalTime time(int hour) {
        return LocalTime.of(hour, 0);
    }

    private static Money rsd(String amount) {
        return new Money(new BigDecimal(amount), "RSD");
    }
}
