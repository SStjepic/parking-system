package rs.ac.uns.sep.team15.psp.transactions.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import rs.ac.uns.sep.team15.psp.transactions.model.MerchantRefundRequest;
import rs.ac.uns.sep.team15.psp.transactions.model.RefundRequestStatus;

public interface MerchantRefundRequestRepository extends JpaRepository<MerchantRefundRequest, UUID> {

    Optional<MerchantRefundRequest> findByTransactionId(UUID transactionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = "transaction")
    @Query("select r from MerchantRefundRequest r where r.transaction.id = :transactionId")
    Optional<MerchantRefundRequest> findByTransactionIdForUpdate(@Param("transactionId") UUID transactionId);

    @Query("select r.id from MerchantRefundRequest r where r.status = :status and r.nextAttemptAt <= :now"
            + " and (r.leaseUntil is null or r.leaseUntil <= :now) order by r.nextAttemptAt")
    List<UUID> findDueIds(@Param("status") RefundRequestStatus status, @Param("now") Instant now,
                          Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @EntityGraph(attributePaths = "transaction")
    @Query("select r from MerchantRefundRequest r where r.id in :ids and r.status = :status"
            + " and r.nextAttemptAt <= :now and (r.leaseUntil is null or r.leaseUntil <= :now)")
    List<MerchantRefundRequest> lockDue(@Param("ids") Collection<UUID> ids,
                                        @Param("status") RefundRequestStatus status,
                                        @Param("now") Instant now);
}