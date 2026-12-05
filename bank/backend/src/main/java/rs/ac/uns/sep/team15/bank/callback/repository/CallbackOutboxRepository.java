package rs.ac.uns.sep.team15.bank.callback.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import rs.ac.uns.sep.team15.bank.callback.model.CallbackOutbox;
import rs.ac.uns.sep.team15.bank.callback.model.OutboxStatus;

public interface CallbackOutboxRepository extends JpaRepository<CallbackOutbox, UUID> {

    Optional<CallbackOutbox> findByEventId(String eventId);

    List<CallbackOutbox> findByTransactionIdOrderByCreatedAtAsc(UUID transactionId);

    long countByStatus(OutboxStatus status);

    @Query("select o.id from CallbackOutbox o where o.status = :pending and o.nextAttemptAt <= :now "
            + "order by o.nextAttemptAt")
    List<UUID> findDueIds(@Param("now") Instant now, @Param("pending") OutboxStatus pending, Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update CallbackOutbox o set o.attempts = o.attempts + 1, o.nextAttemptAt = :lease "
            + "where o.id = :id and o.status = :pending and o.nextAttemptAt <= :now")
    int claim(@Param("id") UUID id, @Param("now") Instant now, @Param("lease") Instant lease,
              @Param("pending") OutboxStatus pending);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update CallbackOutbox o set o.status = :delivered, o.lastError = null "
            + "where o.id = :id and o.status = :pending")
    int markDelivered(@Param("id") UUID id, @Param("pending") OutboxStatus pending,
                      @Param("delivered") OutboxStatus delivered);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update CallbackOutbox o set o.nextAttemptAt = :next, o.lastError = :error "
            + "where o.id = :id and o.status = :pending")
    int markRetry(@Param("id") UUID id, @Param("next") Instant next, @Param("error") String error,
                  @Param("pending") OutboxStatus pending);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update CallbackOutbox o set o.status = :failed, o.lastError = :error "
            + "where o.id = :id and o.status = :pending")
    int markFailed(@Param("id") UUID id, @Param("error") String error, @Param("pending") OutboxStatus pending,
                   @Param("failed") OutboxStatus failed);
}