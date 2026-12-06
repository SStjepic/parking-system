package rs.ac.uns.sep.team15.parkingsystem.vehicle;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

public interface VehicleRepository extends JpaRepository<Vehicle, UUID> {

    List<Vehicle> findByUserIdAndDeletedFalseOrderByLicensePlate(UUID userId);

    /** Includes deleted vehicles, so re-adding a plate can restore its row. */
    Optional<Vehicle> findByUserIdAndLicensePlate(UUID userId, String licensePlate);

    Optional<Vehicle> findByIdAndUserIdAndDeletedFalse(UUID id, UUID userId);

    /** Serializes checkouts and activations of one vehicle (ADR 0010). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Vehicle> findLockedByIdAndUserIdAndDeletedFalse(UUID id, UUID userId);

    /** Includes deleted vehicles: a vehicle deleted while its payment was pending still gets its paid session. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Vehicle> findLockedById(UUID id);
}
