package rs.ac.uns.sep.team15.parkingsystem.payment.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspTransactionStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingOrder;

/** A processed webhook event; its primary key makes redelivery a no-op. Never updated. */
@Entity
@Table(name = "webhook_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WebhookEvent {

    @Id
    @Column(name = "event_id", length = 64, updatable = false)
    private String eventId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private ParkingOrder order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private PspTransactionStatus status;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    public WebhookEvent(String eventId, ParkingOrder order, PspTransactionStatus status, Instant receivedAt) {
        this.eventId = eventId;
        this.order = order;
        this.status = status;
        this.receivedAt = receivedAt;
    }
}
