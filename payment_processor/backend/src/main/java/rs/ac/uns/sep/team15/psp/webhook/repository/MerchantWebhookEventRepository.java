package rs.ac.uns.sep.team15.psp.webhook.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import rs.ac.uns.sep.team15.psp.webhook.model.MerchantWebhookEvent;
import rs.ac.uns.sep.team15.psp.webhook.model.WebhookEventStatus;

public interface MerchantWebhookEventRepository extends JpaRepository<MerchantWebhookEvent, UUID> {

    boolean existsByTransactionIdAndEventTypeAndReportedStatus(UUID transactionId, String eventType,
                                                                String reportedStatus);

    /**
     * Step 1 of claiming: picks due events fairly. No merchant contributes more than
     * :perMerchant events, so one merchant with a huge backlog cannot starve the others.
     * Merchants already being served by this instance are excluded.
     */
    @Query(value = """
            SELECT id FROM (
                SELECT id, next_attempt_at,
                       row_number() OVER (PARTITION BY merchant_id ORDER BY next_attempt_at) AS rn
                FROM merchant_webhook_events
                WHERE status = 'PENDING'
                  AND next_attempt_at <= :now
                  AND merchant_id NOT IN (:excluded)
            ) due
            WHERE rn <= :perMerchant
            ORDER BY next_attempt_at
            LIMIT :total
            """, nativeQuery = true)
    List<UUID> findFairCandidateIds(@Param("now") Instant now,
                                    @Param("perMerchant") int perMerchant,
                                    @Param("total") int total,
                                    @Param("excluded") Collection<UUID> excluded);

    /** Step 2: lock the candidates. SKIP LOCKED (-2) means two PSP instances never take the same event. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("""
           select e from MerchantWebhookEvent e
           where e.id in :ids and e.status = :status and e.nextAttemptAt <= :now
           """)
    List<MerchantWebhookEvent> lockDue(@Param("ids") Collection<UUID> ids,
                                       @Param("status") WebhookEventStatus status,
                                       @Param("now") Instant now);
}