package rs.ac.uns.sep.team15.parkingsystem.payment.service;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.EntityManager;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspTransactionStatus;
import rs.ac.uns.sep.team15.parkingsystem.payment.dto.PaymentWebhook;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingOrder;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingOrderRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.service.PaymentLifecycleService;
import rs.ac.uns.sep.team15.parkingsystem.session.service.PaymentResult;
import rs.ac.uns.sep.team15.parkingsystem.payment.model.WebhookEvent;

/** Processes an authenticated webhook body. Never logs the body. */
@Slf4j
@Service
@RequiredArgsConstructor
public class WebhookService {

    private static final int MAX_OPTIMISTIC_RETRIES = 3;

    private final JsonMapper jsonMapper;
    private final Validator validator;
    private final ParkingOrderRepository orders;
    private final PaymentLifecycleService lifecycle;
    private final EntityManager entityManager;
    private final TransactionTemplate transactions;

    public void handle(String headerEventId, byte[] body, Instant receivedAt) {
        PaymentWebhook event = parse(body);
        if (!event.eventId().equals(headerEventId)) {
            throw new BadRequestException("eventId does not match X-Event-Id");
        }
        Money amount = money(event);
        UUID merchantOrderId = merchantOrderId(event);
        log.info("Webhook event {} received: order {}, {}", event.eventId(), merchantOrderId, event.status());
        PaymentResult result = null;
        if ("PAYMENT".equals(event.type())) {
            PspTransactionStatus status = paymentStatus(event.status());
            if (!status.isFinal()) {
                throw new BadRequestException("status must be final");
            }
            result = new PaymentResult(event.pspTransactionId(), status, amount, event.occurredAt(),
                    "webhook event " + event.eventId(), receivedAt);
        } else if (!"REFUNDED".equals(event.status())) {
            throw new BadRequestException("status must be REFUNDED for a refund event");
        }
        PaymentResult paymentResult = result;
        int retries = 0;
        while (true) {
            try {
                transactions.executeWithoutResult(tx -> apply(event, merchantOrderId, amount, paymentResult, receivedAt));
                return;
            } catch (DataIntegrityViolationException e) {
                // The order lock should prevent this race; the primary key is the backstop. Anything else is a real failure.
                String existingOrderId = transactions.execute(tx -> {
                    WebhookEvent existing = entityManager.find(WebhookEvent.class, event.eventId());
                    return existing == null ? null : existing.getOrder().getMerchantOrderId().toString();
                });
                if (existingOrderId == null) {
                    throw e;
                }
                if (!merchantOrderId.toString().equals(existingOrderId)) {
                    log.error("ALARM: webhook event {} was concurrently used for another order", event.eventId());
                } else {
                    log.warn("Webhook event {} was processed concurrently, ignored", event.eventId());
                }
                return;
            } catch (RuntimeException e) {
                if (!isOptimisticLockConflict(e) || retries >= MAX_OPTIMISTIC_RETRIES) {
                    throw e;
                }
                retries++;
                log.info("Webhook event {} retrying after optimistic lock conflict ({}/{})", event.eventId(),
                        retries, MAX_OPTIMISTIC_RETRIES);
            }
        }
    }

    private static boolean isOptimisticLockConflict(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof OptimisticLockingFailureException || cause instanceof OptimisticLockException) {
                return true;
            }
        }
        return false;
    }

    private void apply(PaymentWebhook event, UUID merchantOrderId, Money amount, PaymentResult result,
                       Instant receivedAt) {
        ParkingOrder order = orders.findLockedByMerchantOrderId(merchantOrderId)
                .orElseThrow(() -> new NotFoundException("Order not found"));
        WebhookEvent seen = entityManager.find(WebhookEvent.class, event.eventId());
        if (seen != null) {
            if (seen.getOrder().getId().equals(order.getId())) {
                log.warn("Webhook event {} is a duplicate, ignored", event.eventId());
            } else {
                log.error("ALARM: webhook event {} was already used for another order, ignored for order {}",
                        event.eventId(), merchantOrderId);
            }
            return;
        }
        // persist, not merge: a racing duplicate must hit the primary key, not overwrite the row.
        entityManager.persist(new WebhookEvent(event.eventId(), order, event.type(), event.status(), receivedAt));
        if (result != null) {
            lifecycle.applyPayment(order, result);
        } else {
            lifecycle.confirmRefund(order, event.eventId(), event.pspTransactionId(), amount, receivedAt);
        }
    }

    private PaymentWebhook parse(byte[] body) {
        PaymentWebhook event;
        try {
            event = jsonMapper.readValue(body, PaymentWebhook.class);
        } catch (JacksonException e) {
            throw new BadRequestException("Malformed webhook body"); // the parser's message may quote the body
        }
        if (event == null) {
            throw new BadRequestException("Malformed webhook body");
        }
        Set<ConstraintViolation<PaymentWebhook>> violations = validator.validate(event);
        if (!violations.isEmpty()) {
            throw new BadRequestException("Invalid webhook field: " + violations.iterator().next().getPropertyPath());
        }
        return event;
    }

    private static Money money(PaymentWebhook event) {
        try {
            return new Money(event.amount(), event.currency());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Invalid amount or currency");
        }
    }

    private static PspTransactionStatus paymentStatus(String status) {
        try {
            return PspTransactionStatus.valueOf(status);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Invalid payment status");
        }
    }

    /** Parking's merchant order IDs are UUIDs, so anything else is an unknown order. */
    private static UUID merchantOrderId(PaymentWebhook event) {
        try {
            return UUID.fromString(event.merchantOrderId());
        } catch (IllegalArgumentException e) {
            throw new NotFoundException("Order not found");
        }
    }
}
