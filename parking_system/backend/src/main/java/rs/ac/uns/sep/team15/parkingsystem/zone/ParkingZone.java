package rs.ac.uns.sep.team15.parkingsystem.zone;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.BadRequestException;

@Entity
@Table(name = "parking_zones")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ParkingZone {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ZoneType type;

    @Column(length = 200)
    private String address;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "min_duration_min", nullable = false)
    private int minDurationMin;

    @Column(name = "max_duration_min", nullable = false)
    private int maxDurationMin;

    @Column(name = "charging_from", nullable = false)
    private LocalTime chargingFrom;

    @Column(name = "charging_to", nullable = false)
    private LocalTime chargingTo;

    @Convert(converter = DaysOfWeekConverter.class)
    @Column(name = "charging_days", nullable = false, length = 62)
    private Set<DayOfWeek> chargingDays;

    @Column(name = "extension_allowed", nullable = false)
    private boolean extensionAllowed;

    @Column(name = "max_extensions", nullable = false)
    private int maxExtensions;

    @OneToMany(mappedBy = "zone", cascade = CascadeType.ALL)
    private List<Tariff> tariffs = new ArrayList<>();

    ParkingZone(String name, ZoneType type, String address, boolean active, int minDurationMin, int maxDurationMin,
                LocalTime chargingFrom, LocalTime chargingTo, Set<DayOfWeek> chargingDays,
                boolean extensionAllowed, int maxExtensions) {
        this.name = name;
        this.type = type;
        this.address = address;
        this.active = active;
        this.minDurationMin = minDurationMin;
        this.maxDurationMin = maxDurationMin;
        this.chargingFrom = chargingFrom;
        this.chargingTo = chargingTo;
        this.chargingDays = chargingDays;
        this.extensionAllowed = extensionAllowed;
        this.maxExtensions = maxExtensions;
    }

    Tariff addTariff(LocalDate validFrom, LocalDate validTo, Set<DayOfWeek> daysOfWeek,
                     LocalTime timeFrom, LocalTime timeTo, Money pricePerHour) {
        Tariff tariff = new Tariff(this, validFrom, validTo, daysOfWeek, timeFrom, timeTo, pricePerHour);
        tariffs.add(tariff);
        return tariff;
    }

    /** The zone's duration range for one order. Kept out of pricing so extensions can apply their own bound. */
    public void requireAllowedDuration(int durationMin) {
        if (durationMin < minDurationMin || durationMin > maxDurationMin) {
            String allowed = minDurationMin == maxDurationMin
                    ? hours(minDurationMin)
                    : "between " + minDurationMin / 60 + " and " + hours(maxDurationMin);
            throw new BadRequestException("Duration must be " + allowed + " in this zone");
        }
    }

    /** Charging hours are {@code [chargingFrom, chargingTo)} on the charging days, in local time. */
    boolean isChargingAt(LocalDateTime local) {
        LocalTime time = local.toLocalTime();
        return chargingDays.contains(local.getDayOfWeek())
                && !time.isBefore(chargingFrom) && time.isBefore(chargingTo);
    }

    private static String hours(int minutes) {
        int hours = minutes / 60;
        return hours == 1 ? "1 hour" : hours + " hours";
    }
}
