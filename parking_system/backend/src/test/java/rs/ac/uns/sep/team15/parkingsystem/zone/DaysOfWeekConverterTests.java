package rs.ac.uns.sep.team15.parkingsystem.zone;

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DaysOfWeekConverterTests {

    private final DaysOfWeekConverter converter = new DaysOfWeekConverter();

    @Test
    void roundTripsInIsoOrder() {
        String column = converter.convertToDatabaseColumn(Set.of(SUNDAY, MONDAY, SATURDAY));

        assertThat(column).isEqualTo("MONDAY,SATURDAY,SUNDAY");
        assertThat(converter.convertToEntityAttribute(column)).containsExactly(MONDAY, SATURDAY, SUNDAY);
        assertThat(converter.convertToEntityAttribute(converter.convertToDatabaseColumn(EnumSet.allOf(DayOfWeek.class))))
                .hasSize(7);
    }

    @Test
    void loadedSetIsUnmodifiable() {
        Set<DayOfWeek> days = converter.convertToEntityAttribute("MONDAY");

        assertThatThrownBy(() -> days.add(SUNDAY)).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void rejectsUnknownOrEmptyDays() {
        assertThatThrownBy(() -> converter.convertToEntityAttribute("MONDAY,FUNDAY"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> converter.convertToEntityAttribute("monday"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> converter.convertToEntityAttribute(""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> converter.convertToDatabaseColumn(Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
