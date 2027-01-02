package rs.ac.uns.sep.team15.psp.webhook.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.transactions.mapper.TransactionMapper;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.webhook.config.WebhookProperties;
import rs.ac.uns.sep.team15.psp.webhook.dto.MerchantWebhookPayload;
import rs.ac.uns.sep.team15.psp.webhook.dto.WebhookJob;
import rs.ac.uns.sep.team15.psp.webhook.model.MerchantWebhookEvent;
import rs.ac.uns.sep.team15.psp.webhook.model.WebhookEventStatus;
import rs.ac.uns.sep.team15.psp.webhook.repository.MerchantWebhookEventRepository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Transactional outbox for merchant webhooks: write inside the status change, read by the worker. */
@Service
@RequiredArgsConstructor
@Slf4j
public class MerchantWebhookOutbox {

    private static final String PAYMENT_EVENT = "PAYMENT";
    private static final String REFUND_EVENT = "REFUND";
    // Placeholder so the NOT IN list is never empty.
    private static final UUID NO_MERCHANT = new UUID(0L, 0L);

    private final MerchantWebhookEventRepository repository;
    private final TransactionMapper transactionMapper;
    private final ObjectMapper objectMapper;
    private final WebhookProperties properties;
    private final Clock clock;

    /**
     * Call this in the same database transaction that moved the transaction to its final status.
     * MANDATORY: failing fast beats silently writing the event outside that transaction.
     *
     * @param globalTransactionId bank reference for supported bank methods; null otherwise
     * @param occurredAt          when the PSP reached this status (for SUCCESS: when the provider confirmed funds)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(PspTransaction tx, String globalTransactionId, Instant occurredAt) {
        TransactionStatus status = tx.getStatus();
        if (!status.isFinal()) {
            throw new IllegalStateException("Webhook is sent only for final statuses, got " + status);
        }
        if (repository.existsByTransactionIdAndEventTypeAndReportedStatus(tx.getId(), PAYMENT_EVENT, status.name())) {
            return;   // already reported; the unique constraint backs this check up
        }

        UUID eventId = UUID.randomUUID();
        MerchantWebhookPayload payload = new MerchantWebhookPayload(
                eventId.toString(),
                PAYMENT_EVENT,
                tx.getMerchantOrderId(),
                tx.getId().toString(),
                status.name(),
                transactionMapper.formatAmount(tx),
                tx.getCurrency(),
                occurredAt.toString(),
                tx.getPaymentMethod() == null ? null : tx.getPaymentMethod().value(),
                status == TransactionStatus.SUCCESS ? globalTransactionId : null);

        repository.save(MerchantWebhookEvent.create(
                eventId, tx.getId(), tx.getMerchantId(), PAYMENT_EVENT, status.name(),
                serialize(payload), clock.instant()));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueRefund(PspTransaction tx, String globalTransactionId, Instant occurredAt) {
        if (tx.getStatus() != TransactionStatus.SUCCESS) {
            throw new IllegalStateException("Refund webhook requires a successful transaction");
        }
        if (repository.existsByTransactionIdAndEventTypeAndReportedStatus(tx.getId(), REFUND_EVENT, "REFUNDED")) {
            return;
        }

        UUID eventId = UUID.randomUUID();
        MerchantWebhookPayload payload = new MerchantWebhookPayload(
                eventId.toString(),
                REFUND_EVENT,
                tx.getMerchantOrderId(),
                tx.getId().toString(),
                "REFUNDED",
                transactionMapper.formatAmount(tx),
                tx.getCurrency(),
                occurredAt.toString(),
                tx.getPaymentMethod() == null ? null : tx.getPaymentMethod().value(),
                globalTransactionId);

        repository.save(MerchantWebhookEvent.create(eventId, tx.getId(), tx.getMerchantId(), REFUND_EVENT,
                "REFUNDED", serialize(payload), clock.instant()));
    }

    /** Claims due events in a short transaction. The HTTP calls happen afterwards, outside it. */
    @Transactional
    public List<WebhookJob> claimBatch(Set<UUID> merchantsInProgress) {
        Instant now = clock.instant();
        Collection<UUID> excluded = merchantsInProgress.isEmpty() ? List.of(NO_MERCHANT) : merchantsInProgress;

        List<UUID> candidates = repository.findFairCandidateIds(
                now, properties.perMerchantBatch(), properties.batchSize(), excluded);
        if (candidates.isEmpty()) {
            return List.of();
        }

        List<WebhookJob> jobs = new ArrayList<>();
        for (MerchantWebhookEvent event : repository.lockDue(candidates, WebhookEventStatus.PENDING, now)) {
            event.lease(now, properties.lease());
            jobs.add(new WebhookJob(event.getId(), event.getMerchantId(), event.getPayload()));
        }
        return jobs;
    }

    @Transactional
    public void markSent(UUID eventId, int httpStatus) {
        repository.findById(eventId)
                .filter(MerchantWebhookEvent::isPending)
                .ifPresent(e -> e.markSent(clock.instant(), httpStatus));
    }

    @Transactional
    public void markFailed(UUID eventId, Integer httpStatus, String error) {
        repository.findById(eventId).filter(MerchantWebhookEvent::isPending).ifPresent(event -> {
            Instant now = clock.instant();
            boolean giveUp = !now.isBefore(event.getCreatedAt().plus(properties.giveUpAfter()));
            Instant next = now.plus(backoff(event.getAttempts() + 1));
            event.recordFailure(httpStatus, error, next, giveUp);
            if (giveUp) {
                log.error("ALERT: webhook event {} for transaction {} was not delivered within {}",
                        event.getId(), event.getTransactionId(), properties.giveUpAfter());
            }
        });
    }

    /** 10s, 20s, 40s ... doubling up to the configured maximum (1 hour). */
    private Duration backoff(int attempt) {
        Duration delay = properties.initialBackoff().multipliedBy(1L << Math.min(attempt - 1, 20));
        return delay.compareTo(properties.maxBackoff()) > 0 ? properties.maxBackoff() : delay;
    }

    private String serialize(MerchantWebhookPayload payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JacksonException e) {
            throw new IllegalStateException("Cannot serialize webhook payload", e);
        }
    }
}