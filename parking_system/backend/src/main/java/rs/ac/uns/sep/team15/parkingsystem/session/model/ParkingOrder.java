package rs.ac.uns.sep.team15.parkingsystem.session.model;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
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
import rs.ac.uns.sep.team15.parkingsystem.common.Money;

@Entity
@Table(name = "parking_orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ParkingOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false, updatable = false)
    private ParkingSession session;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private OrderType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    @Column(name = "duration_min", nullable = false, updatable = false)
    private int durationMin;

    @Embedded
    @AttributeOverride(name = "amount", column = @Column(name = "amount", nullable = false, updatable = false))
    @AttributeOverride(name = "currency", column = @Column(name = "currency", nullable = false, updatable = false, length = 3))
    private Money amount;

    @Column(name = "merchant_order_id", nullable = false, updatable = false)
    private UUID merchantOrderId;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private UUID idempotencyKey;

    @Column(name = "psp_transaction_id", length = 64)
    private String pspTransactionId;

    /** When the PSP confirmed the money, clamped (ADR 0028). Set exactly when a {@code SUCCESS} was applied. */
    @Column(name = "paid_at")
    private Instant paidAt;

    @Version
    private long version;

    /** Also sent to the PSP as {@code merchantTimestamp}, so it must never change. */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public ParkingOrder(ParkingSession session, User user, OrderType type, int durationMin, Money amount,
                 UUID merchantOrderId, UUID idempotencyKey, Instant createdAt) {
        this.session = session;
        this.user = user;
        this.type = type;
        this.status = OrderStatus.CREATED;
        this.durationMin = durationMin;
        this.amount = amount;
        this.merchantOrderId = merchantOrderId;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = createdAt;
        this.updatedAt = createdAt;
    }

    /** The first history row. Call after saving, so the order has its ID. */
    public StatusHistory creationHistory(String reason, User actor) {
        return new StatusHistory(StatusHistory.ORDER, id, null, status, reason, actor, createdAt);
    }

    /** The PSP created the transaction: {@code CREATED -> PENDING_PAYMENT}, with its ID. Save the returned row. */
    public StatusHistory acknowledge(String pspTransactionId, String reason, User actor, Instant now) {
        StatusHistory row = changeStatus(OrderStatus.PENDING_PAYMENT, reason, actor, now);
        this.pspTransactionId = pspTransactionId;
        return row;
    }

    /** A verified {@code SUCCESS} for an open order. Keeps a stored {@code pspTransactionId}. */
    public StatusHistory markPaid(String pspTransactionId, Instant paidAt, String reason, Instant now) {
        StatusHistory row = changeStatus(OrderStatus.PAID, reason, null, now);
        recordPayment(pspTransactionId, paidAt);
        return row;
    }

    /** A {@code FAILED}, {@code ERROR} or {@code EXPIRED} for an open order. */
    public StatusHistory fail(String pspTransactionId, String reason, Instant now) {
        StatusHistory row = changeStatus(OrderStatus.FAILED, reason, null, now);
        if (this.pspTransactionId == null) {
            this.pspTransactionId = pspTransactionId;
        }
        return row;
    }

    /** Nobody paid within the TTL (ADR 0010 § Abandoned payments): {@code CREATED -> CANCELLED}. */
    public StatusHistory cancelAbandoned(String reason, Instant now) {
        return changeStatus(OrderStatus.CANCELLED, reason, null, now);
    }

    /** The money was received but can't be used (overlap, mismatch): {@code PAID -> REFUND_PENDING}. */
    public StatusHistory requireRefund(String reason, Instant now) {
        if (status != OrderStatus.PAID) {
            throw new IllegalStateException("Order " + id + ": only a PAID order can require a refund here, not " + status);
        }
        return changeStatus(OrderStatus.REFUND_PENDING, reason, null, now);
    }

    /** A {@code SUCCESS} after the order already failed or was cancelled (ADR 0010): the money goes back. */
    public StatusHistory refundLatePayment(String pspTransactionId, Instant paidAt, String reason, Instant now) {
        if (status != OrderStatus.FAILED && status != OrderStatus.CANCELLED) {
            throw new IllegalStateException("Order " + id + ": a late payment needs FAILED or CANCELLED, not " + status);
        }
        StatusHistory row = changeStatus(OrderStatus.REFUND_PENDING, reason, null, now);
        recordPayment(pspTransactionId, paidAt);
        return row;
    }

    public StatusHistory refundConfirmed(String reason, Instant now) {
        if (status != OrderStatus.REFUND_PENDING) {
            throw new IllegalStateException("Order " + id + ": refund confirmation needs REFUND_PENDING, not " + status);
        }
        return changeStatus(OrderStatus.REFUNDED, reason, null, now);
    }

    private void recordPayment(String pspTransactionId, Instant paidAt) {
        if (this.pspTransactionId == null) {
            this.pspTransactionId = pspTransactionId;
        }
        this.paidAt = paidAt;
    }

    /** Every status change goes through here, so none happens without its history row. */
    private StatusHistory changeStatus(OrderStatus next, String reason, User actor, Instant now) {
        if (!status.canChangeTo(next)) {
            throw new IllegalStateException("Order " + id + ": " + status + " -> " + next + " is not allowed");
        }
        StatusHistory row = new StatusHistory(StatusHistory.ORDER, id, status, next, reason, actor, now);
        status = next;
        updatedAt = now;
        return row;
    }
}
