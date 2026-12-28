package rs.ac.uns.sep.team15.parkingsystem.session.repository;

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
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingRefundRequest;
import rs.ac.uns.sep.team15.parkingsystem.session.model.RefundRequestStatus;

public interface ParkingRefundRequestRepository extends JpaRepository<ParkingRefundRequest, UUID> {

    boolean existsByOrderId(UUID orderId);

    @Query("select r.id from ParkingRefundRequest r where r.status = :status and r.nextAttemptAt <= :now"
            + " and (r.leaseUntil is null or r.leaseUntil <= :now) order by r.nextAttemptAt")
    List<UUID> findDueIds(@Param("status") RefundRequestStatus status, @Param("now") Instant now,
                          Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = "order")
    @Query("select r from ParkingRefundRequest r where r.id in :ids and r.status = :status"
            + " and r.nextAttemptAt <= :now and (r.leaseUntil is null or r.leaseUntil <= :now)")
    List<ParkingRefundRequest> lockDue(@Param("ids") Collection<UUID> ids,
                                      @Param("status") RefundRequestStatus status,
                                      @Param("now") Instant now);

    @EntityGraph(attributePaths = "order")
    Optional<ParkingRefundRequest> findByOrderId(UUID orderId);
}