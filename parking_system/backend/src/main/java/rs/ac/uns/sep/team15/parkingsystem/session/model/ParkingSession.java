package rs.ac.uns.sep.team15.parkingsystem.session.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.user.User;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.Vehicle;
import rs.ac.uns.sep.team15.parkingsystem.zone.ParkingZone;

@Entity
@Table(name = "parking_sessions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ParkingSession {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id", nullable = false, updatable = false)
    private Vehicle vehicle;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "zone_id", nullable = false, updatable = false)
    private ParkingZone zone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SessionStatus status;

    @Column(name = "start_time")
    private Instant startTime;

    @Column(name = "end_time")
    private Instant endTime;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public ParkingSession(User user, Vehicle vehicle, ParkingZone zone, Instant createdAt) {
        this.user = user;
        this.vehicle = vehicle;
        this.zone = zone;
        this.status = SessionStatus.PENDING_PAYMENT;
        this.createdAt = createdAt;
    }

    /** The first history row. Call after saving, so the session has its ID. */
    public StatusHistory creationHistory(String reason, User actor) {
        return new StatusHistory(StatusHistory.SESSION, id, null, status, reason, actor, createdAt);
    }

    /** Paid time starts: times and status are set together, as the schema requires. */
    public StatusHistory activate(Instant startTime, int durationMin, String reason, Instant now) {
        StatusHistory row = changeStatus(SessionStatus.ACTIVE, reason, now);
        this.startTime = startTime;
        this.endTime = startTime.plus(Duration.ofMinutes(durationMin));
        return row;
    }

    public StatusHistory expire(String reason, Instant at) {
        return changeStatus(SessionStatus.EXPIRED, reason, at);
    }

    public Optional<StatusHistory> extend(Instant paidAt, int durationMin, String reason, Instant now) {
        if (status != SessionStatus.ACTIVE && status != SessionStatus.EXPIRED) {
            throw new IllegalStateException("Session " + id + " cannot be extended from " + status);
        }
        if (durationMin <= 0 || !paidAt.isBefore(endTime)) {
            throw new IllegalStateException("Session " + id + " requires positive duration paid before endTime");
        }
        Instant extendedEnd = endTime.plus(Duration.ofMinutes(durationMin));
        Optional<StatusHistory> reopened = status == SessionStatus.EXPIRED
                ? Optional.of(changeStatus(SessionStatus.ACTIVE, reason, now))
                : Optional.empty();
        endTime = extendedEnd;
        return reopened;
    }

    public StatusHistory cancel(String reason, Instant now) {
        return changeStatus(SessionStatus.CANCELLED, reason, now);
    }

    /** ADR 0010: time decides, so an {@code ACTIVE} session past its end shows as {@code EXPIRED} before the job runs. */
    public SessionStatus displayStatus(Instant now) {
        return status == SessionStatus.ACTIVE && !endTime.isAfter(now) ? SessionStatus.EXPIRED : status;
    }

    /** Every status change goes through here, so none happens without its history row. Always a system change. */
    private StatusHistory changeStatus(SessionStatus next, String reason, Instant now) {
        if (!status.canChangeTo(next)) {
            throw new IllegalStateException("Session " + id + ": " + status + " -> " + next + " is not allowed");
        }
        StatusHistory row = new StatusHistory(StatusHistory.SESSION, id, status, next, reason, null, now);
        status = next;
        return row;
    }
}
