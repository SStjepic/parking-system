package rs.ac.uns.sep.team15.parkingsystem.zone;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.common.Money;

@Entity
@Table(name = "tariffs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Tariff {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "zone_id", nullable = false, updatable = false)
    private ParkingZone zone;

    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Convert(converter = DaysOfWeekConverter.class)
    @Column(name = "days_of_week", nullable = false, length = 62)
    private Set<DayOfWeek> daysOfWeek;

    @Column(name = "time_from", nullable = false)
    private LocalTime timeFrom;

    @Column(name = "time_to", nullable = false)
    private LocalTime timeTo;

    @Embedded
    @AttributeOverride(name = "amount", column = @Column(name = "price_per_hour_amount", nullable = false))
    @AttributeOverride(name = "currency", column = @Column(name = "price_per_hour_currency", nullable = false, length = 3))
    private Money pricePerHour;

    Tariff(ParkingZone zone, LocalDate validFrom, LocalDate validTo, Set<DayOfWeek> daysOfWeek,
           LocalTime timeFrom, LocalTime timeTo, Money pricePerHour) {
        this.zone = zone;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.daysOfWeek = daysOfWeek;
        this.timeFrom = timeFrom;
        this.timeTo = timeTo;
        this.pricePerHour = pricePerHour;
    }

    /** Window {@code [timeFrom, timeTo)} on its days; {@code validFrom} and {@code validTo} are inclusive. */
    boolean matches(LocalDateTime local) {
        LocalDate date = local.toLocalDate();
        LocalTime time = local.toLocalTime();
        return daysOfWeek.contains(local.getDayOfWeek())
                && !time.isBefore(timeFrom) && time.isBefore(timeTo)
                && (validFrom == null || !date.isBefore(validFrom))
                && (validTo == null || !date.isAfter(validTo));
    }
}
