package rs.ac.uns.sep.team15.parkingsystem.session.model;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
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
import rs.ac.uns.sep.team15.parkingsystem.user.User;

/**
 * One row per status change of a session or order (ADR 0010, spec special case 7). Never updated.
 * Built only by the entities' status methods; {@code actor} is {@code null} for system changes.
 */
@Entity
@Table(name = "status_history")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StatusHistory {

    public static final String SESSION = "SESSION";
    public static final String ORDER = "ORDER";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "entity_type", nullable = false, updatable = false, length = 10)
    private String entityType;

    @Column(name = "entity_id", nullable = false, updatable = false)
    private UUID entityId;

    @Column(name = "old_status", updatable = false, length = 20)
    private String oldStatus;

    @Column(name = "new_status", nullable = false, updatable = false, length = 20)
    private String newStatus;

    @Column(updatable = false, length = 200)
    private String reason;

    /** {@code null} when the system made the change (PSP webhook, scheduled job). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_user_id", updatable = false)
    private User actor;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    StatusHistory(String entityType, UUID entityId, Enum<?> oldStatus, Enum<?> newStatus, String reason,
                  User actor, Instant changedAt) {
        this.entityType = entityType;
        this.entityId = entityId;
        this.oldStatus = oldStatus == null ? null : oldStatus.name();
        this.newStatus = newStatus.name();
        this.reason = reason;
        this.actor = actor;
        this.changedAt = changedAt;
    }
}
