package rs.ac.uns.sep.team15.psp.webhook.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.webhook.client.DeliveryResult;
import rs.ac.uns.sep.team15.psp.webhook.client.MerchantWebhookClient;
import rs.ac.uns.sep.team15.psp.webhook.dto.WebhookJob;

/**
 * Delivers outbox events to merchants. Isolation per merchant (performance scenarios 2 and 3):
 *  - events are claimed fairly, at most N per merchant per poll;
 *  - one merchant's events are sent one after another by ONE task, so a slow endpoint holds one thread;
 *  - a merchant that is still being served is not claimed again until its task finishes.
 */
@Component
@Slf4j
public class MerchantWebhookWorker {

    private final MerchantWebhookOutbox outbox;
    private final MerchantWebhookClient sender;
    private final ThreadPoolTaskExecutor executor;
    private final Set<UUID> merchantsInProgress = ConcurrentHashMap.newKeySet();

    public MerchantWebhookWorker(MerchantWebhookOutbox outbox, MerchantWebhookClient sender,
                                @Qualifier("webhookExecutor") ThreadPoolTaskExecutor executor) {
        this.outbox = outbox;
        this.sender = sender;
        this.executor = executor;
    }

    // fixedDelay: polls never overlap within one instance; several instances are safe (SKIP LOCKED).
    @Scheduled(fixedDelayString = "${psp.webhook.poll-interval-ms:2000}")
    public void poll() {
        List<WebhookJob> jobs = outbox.claimBatch(Set.copyOf(merchantsInProgress));

        Map<UUID, List<WebhookJob>> byMerchant = jobs.stream().collect(
                Collectors.groupingBy(WebhookJob::merchantId, LinkedHashMap::new, Collectors.toList()));
        byMerchant.forEach(this::dispatch);
    }

    private void dispatch(UUID merchantId, List<WebhookJob> jobs) {
        merchantsInProgress.add(merchantId);
        try {
            executor.execute(() -> deliverAll(merchantId, jobs));
        } catch (TaskRejectedException e) {
            // Events stay leased and come back after the lease expires; nothing is lost.
            merchantsInProgress.remove(merchantId);
            log.warn("Webhook executor is full, {} events of merchant {} will be retried later",
                    jobs.size(), merchantId);
        }
    }

    private void deliverAll(UUID merchantId, List<WebhookJob> jobs) {
        try {
            jobs.forEach(this::deliver);
        } finally {
            merchantsInProgress.remove(merchantId);
        }
    }

    private void deliver(WebhookJob job) {
        try {
            DeliveryResult result = sender.send(job);
            if (result.delivered()) {
                outbox.markSent(job.eventId(), result.httpStatus());
            } else {
                log.warn("Webhook event {} not delivered: {}", job.eventId(), result.error());
                outbox.markFailed(job.eventId(), result.httpStatus(), result.error());
            }
        } catch (RuntimeException e) {
            // Whatever happens, the event stays PENDING and is retried after its lease expires.
            log.error("Unexpected error while delivering webhook event {}", job.eventId(), e);
        }
    }
}