package rs.ac.uns.sep.team15.bank.payment.repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.model.FailureReason;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, UUID> {

    Optional<BankTransaction> findByIpsReference(String reference);

    Optional<BankTransaction> findByIpsCustomerIdAndIpsRequestId(UUID customerId, String requestId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from BankTransaction t where t.paymentId = :paymentId")
    Optional<BankTransaction> lockByPaymentId(@Param("paymentId") String paymentId);

    Optional<BankTransaction> findByPaymentId(String paymentId);

    Optional<BankTransaction> findByGlobalTransactionId(String globalTransactionId);

    Optional<BankTransaction> findByMerchantIdAndStanAndPspTimestamp(
            UUID merchantId, String stan, Instant pspTimestamp);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankTransaction t set t.used = true, t.version = t.version + 1, t.updatedAt = :now "
            + "where t.id = :id and t.used = false and t.status = :created and t.expiresAt > :now")
    int claimAttempt(@Param("id") UUID id, @Param("now") Instant now, @Param("created") BankTransactionStatus created);

    @Query("select t.id from BankTransaction t where t.status = :created and t.used = false "
            + "and t.expiresAt <= :now order by t.expiresAt")
    List<UUID> findUnusedExpiredIds(@Param("now") Instant now, @Param("created") BankTransactionStatus created,
                                    Pageable pageable);

    /** Returns 1 only for the caller that actually expired the transaction. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankTransaction t set t.status = :expired, t.failureReason = :reason, "
            + "t.version = t.version + 1, t.updatedAt = :now "
            + "where t.id = :id and t.status = :created and t.used = false and t.expiresAt <= :now")
    int expireOne(@Param("id") UUID id, @Param("now") Instant now, @Param("created") BankTransactionStatus created,
                  @Param("expired") BankTransactionStatus expired, @Param("reason") FailureReason reason);

    @Query("select t.id from BankTransaction t where t.status = :created and t.used = true "
            + "and t.updatedAt <= :cutoff order by t.updatedAt")
    List<UUID> findAbandonedIds(@Param("cutoff") Instant cutoff, @Param("created") BankTransactionStatus created,
                                Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankTransaction t set t.status = :failed, t.failureReason = :reason, "
            + "t.version = t.version + 1, t.updatedAt = :now "
            + "where t.id = :id and t.status = :created and t.used = true and t.updatedAt <= :cutoff")
    int failAbandonedOne(@Param("id") UUID id, @Param("now") Instant now, @Param("cutoff") Instant cutoff,
                         @Param("created") BankTransactionStatus created, @Param("failed") BankTransactionStatus failed,
                         @Param("reason") FailureReason reason);

    Optional<BankTransaction> findByMerchantIdAndGlobalTransactionId(UUID merchantId, String globalTransactionId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankTransaction t set t.status = :reversed, t.version = t.version + 1, t.updatedAt = :now "
            + "where t.id = :id and t.status = :reserved")
    int reverseOne(@Param("id") UUID id, @Param("now") Instant now, @Param("reserved") BankTransactionStatus reserved,
                   @Param("reversed") BankTransactionStatus reversed);
}
