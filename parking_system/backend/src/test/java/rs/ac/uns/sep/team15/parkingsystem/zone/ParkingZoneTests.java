package rs.ac.uns.sep.team15.parkingsystem.zone;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.EnumSet;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.parkingsystem.common.exception.BadRequestException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ParkingZoneTests {

    @Test
    void requireAllowedDurationBoundaries() {
        ParkingZone zone = zone(60, 180);

        assertThatCode(() -> zone.requireAllowedDuration(60)).doesNotThrowAnyException();
        assertThatCode(() -> zone.requireAllowedDuration(180)).doesNotThrowAnyException();
        assertThatThrownBy(() -> zone.requireAllowedDuration(0))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Duration must be between 1 and 3 hours in this zone");
        assertThatThrownBy(() -> zone.requireAllowedDuration(240))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Duration must be between 1 and 3 hours in this zone");
    }

    @Test
    void singleAllowedDurationIsNamed() {
        ParkingZone zone = zone(60, 60);

        assertThatCode(() -> zone.requireAllowedDuration(60)).doesNotThrowAnyException();
        assertThatThrownBy(() -> zone.requireAllowedDuration(120))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Duration must be 1 hour in this zone");
    }

    private static ParkingZone zone(int min, int max) {
        return new ParkingZone("Zone", ZoneType.ZONE, null, true, min, max,
                LocalTime.of(7, 0), LocalTime.of(21, 0), EnumSet.allOf(DayOfWeek.class), false, 0);
    }
}
