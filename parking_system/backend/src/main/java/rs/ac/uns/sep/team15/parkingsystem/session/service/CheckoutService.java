package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.ConflictException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.InternalServerErrorException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.PriceChangedException;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspClient;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspTransaction;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.CheckoutRequest;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.CheckoutResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.ExtensionQuoteRequest;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.ExtensionRequest;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderType;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingOrder;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;
import rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingOrderRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingSessionRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.StatusHistoryRepository;
import rs.ac.uns.sep.team15.parkingsystem.user.User;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.Vehicle;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.VehicleRepository;
import rs.ac.uns.sep.team15.parkingsystem.zone.ParkingZone;
import rs.ac.uns.sep.team15.parkingsystem.zone.ParkingZoneRepository;
import rs.ac.uns.sep.team15.parkingsystem.zone.PriceQuote;
import rs.ac.uns.sep.team15.parkingsystem.zone.PricingService;
import rs.ac.uns.sep.team15.parkingsystem.zone.dto.QuoteResponse;

/**
 * ADR 0009: save the order, call the PSP outside any transaction, then record the PSP's answer.
 * Not {@code @Transactional}: each step runs in its own {@link TransactionTemplate} call.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CheckoutService {

    public static final String ACTIVE_SESSION = "This vehicle already has an active parking session";
    public static final String KEY_REUSED = "This checkout was already started with different details";
    static final String EXTENSION_NOT_ALLOWED = "Extensions are not allowed in this zone";
    static final String EXTENSION_NOT_ACTIVE = "Only an active parking session can be extended";
    static final String EXTENSION_PENDING = "This session already has an unresolved extension order";
    static final String EXTENSION_LIMIT = "The maximum number of extensions has been reached";
    static final String REASON_CHECKOUT = "CHECKOUT";
    static final String REASON_PSP_INIT = "PSP_INIT";

    private final ParkingZoneRepository zones;
    private final UserRepository users;
    private final VehicleRepository vehicles;
    private final ParkingSessionRepository sessions;
    private final ParkingOrderRepository orders;
    private final StatusHistoryRepository history;
    private final PricingService pricing;
    private final PspClient pspClient;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public CheckoutResponse checkout(UUID userId, CheckoutRequest request) {
        OrderSnapshot order = findRepeat(userId, request).orElseGet(() -> create(userId, request));
        if (order.status().isClosed()) {
            return new CheckoutResponse(order.sessionId(), order.merchantOrderId(), order.status(), null);
        }
        return initPayment(order, userId);
    }

    public CheckoutResponse extend(UUID userId, UUID sessionId, ExtensionRequest request) {
        OrderSnapshot order = findExtensionRepeat(userId, sessionId, request)
                .orElseGet(() -> createExtension(userId, sessionId, request));
        if (order.status().isClosed()) {
            return new CheckoutResponse(order.sessionId(), order.merchantOrderId(), order.status(), null);
        }
        return initPayment(order, userId);
    }

    public QuoteResponse extensionQuote(UUID userId, UUID sessionId, ExtensionQuoteRequest request) {
        return transactions.execute(tx -> {
            ParkingSession session = sessions.findByIdAndUserId(sessionId, userId)
                    .orElseThrow(() -> new NotFoundException("Session not found"));
            Instant now = Instant.now(clock);
            validateExtension(session, sessionId, request.durationMin(), now);
            ParkingZone zone = session.getZone();
            PriceQuote quote = pricing.price(zone, session.getEndTime(), request.durationMin());
            return new QuoteResponse(zone.getId(), request.durationMin(), quote.price(), quote.tariff().getId(),
                    session.getEndTime());
        });
    }

    /** Also the seam for extension orders (F7). {@code actorUserId} is the user who asked to pay. */
    CheckoutResponse initPayment(OrderSnapshot order, UUID actorUserId) {
        PspTransaction transaction = pspClient.initTransaction(order.merchantOrderId(), order.amount(), order.createdAt());
        OrderStatus status = transactions.execute(tx ->
                acknowledge(order.orderId(), transaction.pspTransactionId(), actorUserId));
        String paymentUrl = status == OrderStatus.PENDING_PAYMENT ? transaction.paymentUrl() : null;
        return new CheckoutResponse(order.sessionId(), order.merchantOrderId(), status, paymentUrl);
    }

    private Optional<OrderSnapshot> findRepeat(UUID userId, CheckoutRequest request) {
        return transactions.execute(tx -> orders.findByUserIdAndIdempotencyKey(userId, request.idempotencyKey())
                .map(order -> {
                    requireSameDetails(order, request);
                    return OrderSnapshot.of(order);
                }));
    }

    private OrderSnapshot create(UUID userId, CheckoutRequest request) {
        try {
            return transactions.execute(tx -> insert(userId, request));
        } catch (DataIntegrityViolationException e) {
            // A concurrent request with the same key won the unique constraint (ADR 0009); this tx is rolled back.
            return findRepeat(userId, request).orElseThrow(() -> e);
        }
    }

    private Optional<OrderSnapshot> findExtensionRepeat(UUID userId, UUID sessionId, ExtensionRequest request) {
        return transactions.execute(tx -> orders.findByUserIdAndIdempotencyKey(userId, request.idempotencyKey())
                .map(order -> {
                    requireSameExtensionDetails(order, sessionId, request);
                    return OrderSnapshot.of(order);
                }));
    }

    private OrderSnapshot createExtension(UUID userId, UUID sessionId, ExtensionRequest request) {
        try {
            return transactions.execute(tx -> insertExtension(userId, sessionId, request));
        } catch (DataIntegrityViolationException e) {
            return findExtensionRepeat(userId, sessionId, request).orElseThrow(() -> e);
        }
    }

    private OrderSnapshot insertExtension(UUID userId, UUID sessionId, ExtensionRequest request) {
        UUID vehicleId = sessions.findVehicleIdByIdAndUserId(sessionId, userId)
                .orElseThrow(() -> new NotFoundException("Session not found"));
        vehicles.findLockedById(vehicleId).orElseThrow(() -> new NotFoundException("Vehicle not found"));
        ParkingSession session = sessions.findLockedByIdAndUserId(sessionId, userId)
                .orElseThrow(() -> new NotFoundException("Session not found"));

        Optional<ParkingOrder> repeated = orders.findByUserIdAndIdempotencyKey(userId, request.idempotencyKey());
        if (repeated.isPresent()) {
            ParkingOrder order = repeated.get();
            requireSameExtensionDetails(order, sessionId, request);
            return OrderSnapshot.of(order);
        }

        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        ParkingZone zone = session.getZone();
        validateExtension(session, sessionId, request.durationMin(), now);
        Money price = pricing.price(zone, session.getEndTime(), request.durationMin()).price();
        if (!price.equals(request.expectedPrice())) {
            throw new PriceChangedException(price);
        }

        User user = users.getReferenceById(userId);
        ParkingOrder order = orders.saveAndFlush(new ParkingOrder(session, user, OrderType.EXTENSION,
                request.durationMin(), price, UUID.randomUUID(), request.idempotencyKey(), now));
        history.save(order.creationHistory("EXTENSION_CHECKOUT", user));
        log.info("Extension order {} created, {} {}", order.getMerchantOrderId(), price.amount(), price.currency());
        return OrderSnapshot.of(order);
    }

    private void validateExtension(ParkingSession session, UUID sessionId, int durationMin, Instant now) {
        if (session.getStatus() != SessionStatus.ACTIVE || !session.getEndTime().isAfter(now)) {
            throw new ConflictException(EXTENSION_NOT_ACTIVE);
        }
        ParkingZone zone = session.getZone();
        if (!zone.isExtensionAllowed()) {
            throw new BadRequestException(EXTENSION_NOT_ALLOWED);
        }
        zone.requireAllowedDuration(durationMin);
        if (orders.existsBySessionIdAndTypeAndStatusIn(sessionId, OrderType.EXTENSION,
                Set.of(OrderStatus.CREATED, OrderStatus.PENDING_PAYMENT, OrderStatus.REFUND_PENDING))) {
            throw new ConflictException(EXTENSION_PENDING);
        }
        if (orders.countBySessionIdAndTypeAndStatus(sessionId, OrderType.EXTENSION, OrderStatus.PAID)
                >= zone.getMaxExtensions()) {
            throw new ConflictException(EXTENSION_LIMIT);
        }
    }

    private OrderSnapshot insert(UUID userId, CheckoutRequest request) {
        ParkingZone zone = zones.findByIdAndActiveTrue(request.zoneId())
                .orElseThrow(() -> new NotFoundException("Zone not found"));
        zone.requireAllowedDuration(request.durationMin());
        Vehicle vehicle = vehicles.findLockedByIdAndUserIdAndDeletedFalse(request.vehicleId(), userId)
                .orElseThrow(() -> new NotFoundException("Vehicle not found"));
        // Milliseconds: the value sent to the PSP must equal the stored one on every retry.
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        if (sessions.existsByVehicleIdAndStatusAndEndTimeAfter(request.vehicleId(), SessionStatus.ACTIVE, now)) {
            throw new ConflictException(ACTIVE_SESSION);
        }
        Money price = pricing.price(zone, now, request.durationMin()).price();
        if (!price.equals(request.expectedPrice())) {
            throw new PriceChangedException(price);
        }
        User user = users.getReferenceById(userId); // a proxy for the FK, no query
        ParkingSession session = sessions.save(new ParkingSession(user, vehicle, zone, now));
        ParkingOrder order = orders.saveAndFlush(new ParkingOrder(session, user, OrderType.INITIAL,
                request.durationMin(), price, UUID.randomUUID(), request.idempotencyKey(), now));
        history.save(session.creationHistory(REASON_CHECKOUT, user));
        history.save(order.creationHistory(REASON_CHECKOUT, user));
        log.info("Order {} created, {} {}", order.getMerchantOrderId(), price.amount(), price.currency());
        return OrderSnapshot.of(order);
    }

    private OrderStatus acknowledge(UUID orderId, String pspTransactionId, UUID actorUserId) {
        // Locked, so concurrent retries of one order apply the PSP's answer one at a time.
        ParkingOrder order = orders.findLockedById(orderId).orElseThrow();
        if (order.getStatus() == OrderStatus.CREATED) {
            history.save(order.acknowledge(pspTransactionId, REASON_PSP_INIT, users.getReferenceById(actorUserId),
                    Instant.now(clock)));
            log.info("Order {} acknowledged by the PSP as {}", order.getMerchantOrderId(), pspTransactionId);
        } else if (order.getPspTransactionId() != null && !order.getPspTransactionId().equals(pspTransactionId)) {
            throw new InternalServerErrorException("PSP returned transaction " + pspTransactionId + " for order "
                    + order.getMerchantOrderId() + ", which has " + order.getPspTransactionId());
        }
        return order.getStatus();
    }

    private static void requireSameDetails(ParkingOrder order, CheckoutRequest request) {
        ParkingSession session = order.getSession();
        // Proxy IDs: comparing them loads neither the zone nor the vehicle.
        if (order.getType() != OrderType.INITIAL
                || !session.getZone().getId().equals(request.zoneId())
                || !session.getVehicle().getId().equals(request.vehicleId())
                || order.getDurationMin() != request.durationMin()) {
            throw new ConflictException(KEY_REUSED);
        }
    }

    private static void requireSameExtensionDetails(ParkingOrder order, UUID sessionId, ExtensionRequest request) {
        if (order.getType() != OrderType.EXTENSION
                || !order.getSession().getId().equals(sessionId)
                || order.getDurationMin() != request.durationMin()
                || !order.getAmount().equals(request.expectedPrice())) {
            throw new ConflictException(KEY_REUSED);
        }
    }
}
