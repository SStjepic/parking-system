package rs.ac.uns.sep.team15.parkingsystem.zone;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParkingZoneRepository extends JpaRepository<ParkingZone, UUID> {

    @EntityGraph(attributePaths = "tariffs")
    List<ParkingZone> findByActiveTrueOrderByName();

    @EntityGraph(attributePaths = "tariffs")
    Optional<ParkingZone> findByIdAndActiveTrue(UUID id);
}
