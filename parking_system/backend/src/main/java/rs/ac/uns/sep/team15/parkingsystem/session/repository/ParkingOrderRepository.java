package rs.ac.uns.sep.team15.parkingsystem.session.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderType;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingOrder;

public interface ParkingOrderRepository extends JpaRepository<ParkingOrder, UUID> {

    @EntityGraph(attributePaths = "session")
    Optional<ParkingOrder> findByUserIdAndIdempotencyKey(UUID userId, UUID idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ParkingOrder> findLockedById(UUID id);

    /** Serializes every change of one order. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ParkingOrder> findLockedByMerchantOrderId(UUID merchantOrderId);

    @EntityGraph(attributePaths = {"session", "session.zone", "session.vehicle"})
    Optional<ParkingOrder> findByMerchantOrderIdAndUserId(UUID merchantOrderId, UUID userId);

    @Query("select o.id from ParkingOrder o where o.status = :status and o.createdAt <= :cutoff")
    List<UUID> findIdsCreatedBy(OrderStatus status, Instant cutoff);

    @Query("""
            select o.merchantOrderId from ParkingOrder o
            where o.status in :statuses and (:firstBatch = true or o.merchantOrderId > :after)
            order by o.merchantOrderId
            """)
    List<UUID> findMerchantIdsForStatusCheck(List<OrderStatus> statuses, boolean firstBatch, UUID after, Pageable page);

    @EntityGraph(attributePaths = {"session", "session.zone", "session.vehicle"})
    Page<ParkingOrder> findByUserId(UUID userId, Pageable pageable);

    @EntityGraph(attributePaths = {"session", "session.zone", "session.vehicle"})
    List<ParkingOrder> findBySessionIdOrderByCreatedAtAscIdAsc(UUID sessionId);

    boolean existsBySessionIdAndTypeAndStatusIn(UUID sessionId, OrderType type, Collection<OrderStatus> statuses);

    long countBySessionIdAndTypeAndStatus(UUID sessionId, OrderType type, OrderStatus status);
}
