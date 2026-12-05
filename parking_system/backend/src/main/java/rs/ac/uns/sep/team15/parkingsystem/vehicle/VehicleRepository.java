package rs.ac.uns.sep.team15.parkingsystem.vehicle;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface VehicleRepository extends JpaRepository<Vehicle, UUID> {

    List<Vehicle> findByUserIdAndDeletedFalseOrderByLicensePlate(UUID userId);

    /** Includes deleted vehicles, so re-adding a plate can restore its row. */
    Optional<Vehicle> findByUserIdAndLicensePlate(UUID userId, String licensePlate);

    Optional<Vehicle> findByIdAndUserIdAndDeletedFalse(UUID id, UUID userId);
}
