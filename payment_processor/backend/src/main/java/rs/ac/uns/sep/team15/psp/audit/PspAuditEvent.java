package rs.ac.uns.sep.team15.psp.audit;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "psp_audit_event")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PspAuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Column(name = "actor_email", length = 254)
    private String actorEmail;

    @Column(name = "resource_id")
    private UUID resourceId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AuditAction action;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public PspAuditEvent(AuditAction action, UUID actorUserId, String actorEmail,
                         String ipAddress, UUID resourceId, Instant createdAt) {
        this.action = action;
        this.actorUserId = actorUserId;
        this.actorEmail = actorEmail;
        this.ipAddress = ipAddress;
        this.resourceId = resourceId;
        this.createdAt = createdAt;
    }
}
