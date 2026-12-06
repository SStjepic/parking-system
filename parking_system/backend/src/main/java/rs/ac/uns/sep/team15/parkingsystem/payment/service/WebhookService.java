package rs.ac.uns.sep.team15.parkingsystem.payment.service;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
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
        if (!event.status().isFinal()) {
            throw new BadRequestException("status must be final");
        }
        Money amount = money(event);
        UUID merchantOrderId = merchantOrderId(event);
        log.info("Webhook event {} received: order {}, {}", event.eventId(), merchantOrderId, event.status());
        PaymentResult result = new PaymentResult(event.pspTransactionId(), event.status(), amount, event.occurredAt(),
                "webhook event " + event.eventId(), receivedAt);
        try {
            transactions.executeWithoutResult(tx -> apply(event, merchantOrderId, result));
        } catch (DataIntegrityViolationException e) {
            // The order lock should prevent this race; the primary key is the backstop. Anything else is a real failure.
            if (transactions.execute(tx -> entityManager.find(WebhookEvent.class, event.eventId())) == null) {
                throw e;
            }
            log.warn("Webhook event {} was processed concurrently, ignored", event.eventId());
        }
    }

    private void apply(PaymentWebhook event, UUID merchantOrderId, PaymentResult result) {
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
        entityManager.persist(new WebhookEvent(event.eventId(), order, event.status(), result.receivedAt()));
        lifecycle.applyPayment(order, result);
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

    /** Parking's merchant order IDs are UUIDs, so anything else is an unknown order. */
    private static UUID merchantOrderId(PaymentWebhook event) {
        try {
            return UUID.fromString(event.merchantOrderId());
        } catch (IllegalArgumentException e) {
            throw new NotFoundException("Order not found");
        }
    }
}
