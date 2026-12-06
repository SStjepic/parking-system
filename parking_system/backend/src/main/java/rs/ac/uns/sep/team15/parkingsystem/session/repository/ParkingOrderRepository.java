package rs.ac.uns.sep.team15.parkingsystem.session.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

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
}
