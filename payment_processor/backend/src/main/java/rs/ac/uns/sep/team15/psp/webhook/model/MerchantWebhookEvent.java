package rs.ac.uns.sep.team15.psp.webhook.model;

import java.time.Instant;
import java.time.Duration;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** One notification for a merchant about a final transaction status, delivered at least once. */
@Entity
@Table(name = "merchant_webhook_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MerchantWebhookEvent {

    private static final int MAX_ERROR_LENGTH = 500;

    /** Assigned by the PSP before saving, because it is part of the signed payload. */
    @Id
    private UUID id;

    // A null version tells Spring Data the row is new (plain INSERT, no SELECT first).
    @Version
    private Long version;

    @Column(name = "transaction_id", nullable = false)
    private UUID transactionId;

    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Column(name = "event_type", nullable = false, length = 16)
    private String eventType;

    @Column(name = "reported_status", nullable = false, length = 16)
    private String reportedStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private WebhookEventStatus status;

    /** The exact JSON that is signed and sent. Never rebuilt, so every retry carries the same content. */
    @Column(nullable = false, columnDefinition = "text")
    private String payload;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_http_status")
    private Integer lastHttpStatus;

    @Column(name = "last_error", length = MAX_ERROR_LENGTH)
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    public static MerchantWebhookEvent create(UUID eventId, UUID transactionId, UUID merchantId,
                                              String eventType, String reportedStatus, String payload, Instant now) {
        MerchantWebhookEvent e = new MerchantWebhookEvent();
        e.id = eventId;
        e.transactionId = transactionId;
        e.merchantId = merchantId;
        e.eventType = eventType;
        e.reportedStatus = reportedStatus;
        e.status = WebhookEventStatus.PENDING;
        e.payload = payload;
        e.nextAttemptAt = now;
        e.createdAt = now;
        return e;
    }

    public boolean isPending() {
        return status == WebhookEventStatus.PENDING;
    }

    /** Reserves the event for the claiming worker; nobody else picks it up until the lease runs out. */
    public void lease(Instant now, Duration leaseDuration) {
        this.nextAttemptAt = now.plus(leaseDuration);
    }

    public void markSent(Instant now, int httpStatus) {
        this.status = WebhookEventStatus.SENT;
        this.attempts++;
        this.lastHttpStatus = httpStatus;
        this.lastError = null;
        this.sentAt = now;
    }

    public void recordFailure(Integer httpStatus, String error, Instant nextAttemptAt, boolean giveUp) {
        this.attempts++;
        this.lastHttpStatus = httpStatus;
        this.lastError = error == null ? null : error.substring(0, Math.min(error.length(), MAX_ERROR_LENGTH));
        if (giveUp) {
            this.status = WebhookEventStatus.FAILED;
        } else {
            this.nextAttemptAt = nextAttemptAt;
        }
    }
}