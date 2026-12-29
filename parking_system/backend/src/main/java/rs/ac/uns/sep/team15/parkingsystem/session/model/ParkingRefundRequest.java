package rs.ac.uns.sep.team15.parkingsystem.session.model;

import java.time.Duration;
import java.time.Instant;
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

@Entity
@Table(name = "parking_refund_requests")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ParkingRefundRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "parking_order_id", nullable = false, updatable = false, unique = true)
    private ParkingOrder order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RefundRequestStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "lease_until")
    private Instant leaseUntil;

    @Column(name = "last_http_status")
    private Integer lastHttpStatus;

    @Column(name = "last_error", length = 200)
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Version
    private long version;

    public static ParkingRefundRequest create(ParkingOrder order, Instant now) {
        ParkingRefundRequest request = new ParkingRefundRequest();
        request.order = order;
        request.status = RefundRequestStatus.PENDING;
        request.nextAttemptAt = now;
        request.createdAt = now;
        return request;
    }

    public void lease(Instant now, Duration duration) {
        requirePending();
        attempts++;
        leaseUntil = now.plus(duration);
    }

    public void submitted(Instant now, Integer httpStatus) {
        requirePending();
        status = RefundRequestStatus.SUBMITTED;
        submittedAt = now;
        lastHttpStatus = httpStatus;
        lastError = null;
        leaseUntil = null;
    }

    public void retry(Instant nextAttemptAt, Integer httpStatus, String error) {
        requirePending();
        this.nextAttemptAt = nextAttemptAt;
        this.lastHttpStatus = httpStatus;
        this.lastError = safeError(error);
        leaseUntil = null;
    }

    public void fail(Integer httpStatus, String error) {
        requirePending();
        status = RefundRequestStatus.FAILED;
        lastHttpStatus = httpStatus;
        lastError = safeError(error);
        leaseUntil = null;
    }

    private void requirePending() {
        if (status != RefundRequestStatus.PENDING) {
            throw new IllegalStateException("Refund request " + id + " is already " + status);
        }
    }

    private static String safeError(String error) {
        return error == null ? null : error.substring(0, Math.min(error.length(), 200));
    }
}