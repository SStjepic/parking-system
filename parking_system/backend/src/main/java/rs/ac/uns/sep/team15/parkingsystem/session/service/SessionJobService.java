package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderType;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingOrder;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;
import rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingOrderRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingSessionRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.StatusHistoryRepository;

/**
 * Time-driven transitions (ADR 0010). Each row is re-checked and changed in its own transaction, so one broken row
 * doesn't block the rest, and a row changes exactly once even if two instances run the same job.
 */
@Slf4j
@Service
public class SessionJobService {

    static final String ORDER_TTL = "ORDER_TTL";
    static final String ORDER_CANCELLED = "ORDER_CANCELLED";
    static final String SESSION_ENDED = "SESSION_ENDED";

    private final ParkingOrderRepository orders;
    private final ParkingSessionRepository sessions;
    private final StatusHistoryRepository history;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final Duration orderTtl;

    public SessionJobService(ParkingOrderRepository orders, ParkingSessionRepository sessions,
                             StatusHistoryRepository history, TransactionTemplate transactions, Clock clock,
                             @Value("${app.jobs.order-ttl}") Duration orderTtl) {
        if (orderTtl.isZero() || orderTtl.isNegative()) {
            throw new IllegalArgumentException("app.jobs.order-ttl must be positive, was " + orderTtl);
        }
        this.orders = orders;
        this.sessions = sessions;
        this.history = history;
        this.transactions = transactions;
        this.clock = clock;
        this.orderTtl = orderTtl;
    }

    /** {@code CREATED} orders nobody paid for. {@code PENDING_PAYMENT} ones wait for the PSP's final status. */
    public int cancelAbandonedOrders() {
        Instant now = Instant.now(clock);
        Instant cutoff = now.minus(orderTtl);
        return forEach("cancelAbandonedOrders", orders.findIdsCreatedBy(OrderStatus.CREATED, cutoff),
                id -> transactions.execute(tx -> cancelAbandoned(id, cutoff, now)));
    }

    public int expireEndedSessions() {
        Instant now = Instant.now(clock);
        return forEach("expireEndedSessions", sessions.findIdsEndedBy(SessionStatus.ACTIVE, now),
                id -> transactions.execute(tx -> expire(id, now)));
    }

    /** The order lock serializes with the webhook and checkout's acknowledge. Lock order: order, then session. */
    private boolean cancelAbandoned(UUID orderId, Instant cutoff, Instant now) {
        ParkingOrder order = orders.findLockedById(orderId).orElseThrow();
        if (order.getStatus() != OrderStatus.CREATED || order.getCreatedAt().isAfter(cutoff)) {
            return false;
        }
        history.save(order.cancelAbandoned(ORDER_TTL, now));
        // ADR 0010: only a failed or cancelled INITIAL order cancels its session.
        if (order.getType() == OrderType.INITIAL) {
            history.save(order.getSession().cancel(ORDER_CANCELLED, now));
        }
        log.info("Order {}: CREATED -> CANCELLED, not paid within {}", order.getMerchantOrderId(), orderTtl);
        return true;
    }

    /** No lock: {@code @Version} fails the commit if anything changed the session meanwhile. */
    private boolean expire(UUID sessionId, Instant now) {
        ParkingSession session = sessions.findById(sessionId).orElseThrow();
        if (session.getStatus() != SessionStatus.ACTIVE || session.getEndTime().isAfter(now)) {
            return false;
        }
        history.save(session.expire(SESSION_ENDED, session.getEndTime()));
        return true;
    }

    private static int forEach(String job, List<UUID> ids, Predicate<UUID> change) {
        long started = System.nanoTime();
        int changed = 0;
        for (UUID id : ids) {
            try {
                if (change.test(id)) {
                    changed++;
                }
            } catch (ObjectOptimisticLockingFailureException e) {
                log.info("{}: {} changed concurrently, skipped until the next run", job, id);
            } catch (RuntimeException e) {
                log.error("{}: {} failed", job, id, e);
            }
        }
        if (changed > 0) {
            log.info("{}: {} of {} changed in {} ms", job, changed, ids.size(), (System.nanoTime() - started) / 1_000_000);
        }
        return changed;
    }
}
