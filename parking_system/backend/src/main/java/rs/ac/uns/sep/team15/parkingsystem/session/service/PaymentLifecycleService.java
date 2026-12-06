package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspTransactionStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderType;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingOrder;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingSessionRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.StatusHistoryRepository;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.VehicleRepository;

/**
 * Applies a final PSP status to an order and its session (ADR 0010, ADR 0017). Knows nothing about HTTP.
 * The caller locks the order first and calls this in the same transaction, so events of one order apply one at a time.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentLifecycleService {

    static final String AMOUNT_MISMATCH = "AMOUNT_MISMATCH";
    static final String TRANSACTION_MISMATCH = "TRANSACTION_MISMATCH";
    static final String OVERLAP = "OVERLAP";
    static final String SESSION_CANCELLED = "SESSION_CANCELLED";
    static final String PAID_TIME_ENDED = "PAID_TIME_ENDED";
    static final String ORDER_FAILED = "ORDER_FAILED";

    private final ParkingSessionRepository sessions;
    private final VehicleRepository vehicles;
    private final StatusHistoryRepository history;

    @Transactional(propagation = Propagation.MANDATORY)
    public void applyPayment(ParkingOrder lockedOrder, PaymentResult result) {
        if (lockedOrder.getType() == OrderType.EXTENSION) {
            throw new IllegalStateException("Extension orders are handled from F7");
        }
        String mismatch = mismatch(lockedOrder, result);
        if (result.status() == PspTransactionStatus.SUCCESS) {
            applySuccess(lockedOrder, result, mismatch);
        } else {
            applyFailure(lockedOrder, result, mismatch);
        }
    }

    private void applySuccess(ParkingOrder order, PaymentResult result, String mismatch) {
        String reason = "PSP_SUCCESS (" + result.source() + ")";
        Instant now = result.receivedAt();
        Instant paidAt = clamp(result.occurredAt(), order.getCreatedAt(), now);
        UUID merchantOrderId = order.getMerchantOrderId();
        switch (order.getStatus()) {
            case CREATED, PENDING_PAYMENT -> {
                history.save(order.markPaid(result.pspTransactionId(), paidAt, reason, now));
                if (mismatch != null) {
                    log.error("ALARM: {} for order {} ({}); order goes to refund", mismatch, merchantOrderId,
                            result.source());
                    refund(order, mismatch, now);
                    return;
                }
                activate(order, paidAt, reason, now);
            }
            case FAILED, CANCELLED -> {
                if (mismatch != null) {
                    log.error("ALARM: {} for late payment of order {} ({})", mismatch, merchantOrderId, result.source());
                }
                OrderStatus old = order.getStatus();
                history.save(order.refundLatePayment(result.pspTransactionId(), paidAt,
                        mismatch == null ? reason : reason + ", " + mismatch, now));
                log.info("Order {}: {} -> REFUND_PENDING, payment arrived after the order closed", merchantOrderId, old);
            }
            case PAID, REFUND_PENDING, REFUNDED -> {
                if (mismatch != null) {
                    log.error("ALARM: {} in a SUCCESS for order {}, already {} ({})", mismatch, merchantOrderId,
                            order.getStatus(), result.source());
                } else {
                    log.info("SUCCESS for order {} ignored, already {} ({})", merchantOrderId, order.getStatus(),
                            result.source());
                }
            }
        }
    }

    /** Lock order: order (held by the caller), then vehicle, so two activations of one vehicle can't both pass. */
    private void activate(ParkingOrder order, Instant start, String reason, Instant now) {
        ParkingSession session = order.getSession();
        UUID vehicleId = session.getVehicle().getId();
        vehicles.findLockedById(vehicleId).orElseThrow(); // lock the db row
        Instant end = start.plus(Duration.ofMinutes(order.getDurationMin()));
        if (sessions.existsOverlap(vehicleId, start, end)) {
            log.warn("Order {} overlaps another session of its vehicle; order goes to refund", order.getMerchantOrderId());
            refund(order, OVERLAP, now);
            return;
        }
        history.save(session.activate(start, order.getDurationMin(), reason, now));
        if (!session.getEndTime().isAfter(now)) {
            history.save(session.expire(PAID_TIME_ENDED, now));
        }
        log.info("Order {}: -> PAID, session {} -> {}", order.getMerchantOrderId(), session.getId(), session.getStatus());
    }

    private void refund(ParkingOrder order, String reason, Instant now) {
        history.save(order.requireRefund(reason, now));
        history.save(order.getSession().cancel(SESSION_CANCELLED, now));
        log.info("Order {}: PAID -> REFUND_PENDING ({}), session cancelled", order.getMerchantOrderId(), reason);
    }

    private void applyFailure(ParkingOrder order, PaymentResult result, String mismatch) {
        UUID merchantOrderId = order.getMerchantOrderId();
        if (order.getStatus().isClosed()) {
            log.info("{} for order {} ignored, already {} ({})", result.status(), merchantOrderId, order.getStatus(),
                    result.source());
            return;
        }
        if (mismatch != null) {
            log.error("ALARM: {} in a {} for order {}, ignored ({})", mismatch, result.status(), merchantOrderId,
                    result.source());
            return;
        }
        OrderStatus old = order.getStatus();
        Instant now = result.receivedAt();
        history.save(order.fail(result.pspTransactionId(), "PSP_" + result.status() + " (" + result.source() + ")", now));
        history.save(order.getSession().cancel(ORDER_FAILED, now));
        log.info("Order {}: {} -> FAILED ({}), session cancelled", merchantOrderId, old, result.status());
    }

    /** {@code null} if the result matches the stored order. The PSP's transaction ID counts only once stored. */
    private static String mismatch(ParkingOrder order, PaymentResult result) {
        if (!order.getAmount().currency().equals(result.amount().currency())
                || order.getAmount().amount().compareTo(result.amount().amount()) != 0) {
            return AMOUNT_MISMATCH;
        }
        if (order.getPspTransactionId() != null && !order.getPspTransactionId().equals(result.pspTransactionId())) {
            return TRANSACTION_MISMATCH;
        }
        return null;
    }

    /** ADR 0010: the PSP's clock is trusted only between order creation and receipt. */
    static Instant clamp(Instant occurredAt, Instant from, Instant to) {
        if (occurredAt.isBefore(from)) {
            return from;
        }
        return occurredAt.isAfter(to) ? to : occurredAt;
    }
}
