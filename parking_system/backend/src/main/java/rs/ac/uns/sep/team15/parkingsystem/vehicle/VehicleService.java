package rs.ac.uns.sep.team15.parkingsystem.vehicle;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.ConflictException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.dto.CreateVehicleRequest;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.dto.VehicleResponse;

@Service
@RequiredArgsConstructor
public class VehicleService {

    static final String DUPLICATE_PLATE = "You already have a vehicle with this license plate";

    private final VehicleRepository vehicles;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<VehicleResponse> list(UUID userId) {
        return vehicles.findByUserIdAndDeletedFalseOrderByLicensePlate(userId).stream()
                .map(VehicleService::toResponse)
                .toList();
    }

    @Transactional
    public VehicleResponse add(UUID userId, CreateVehicleRequest request) {
        Optional<Vehicle> existing = vehicles.findByUserIdAndLicensePlate(userId, request.licensePlate());
        if (existing.isPresent()) {
            Vehicle vehicle = existing.get();
            if (!vehicle.isDeleted()) {
                throw new ConflictException(DUPLICATE_PLATE);
            }
            vehicle.restore(request.name());
            return toResponse(vehicle);
        }
        try {
            // The unique constraint catches concurrent adds of the same plate.
            return toResponse(vehicles.saveAndFlush(
                    new Vehicle(userId, request.licensePlate(), request.name(), Instant.now(clock))));
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException(DUPLICATE_PLATE);
        }
    }

    @Transactional
    public void delete(UUID userId, UUID vehicleId) {
        vehicles.findByIdAndUserIdAndDeletedFalse(vehicleId, userId)
                .orElseThrow(() -> new NotFoundException("Vehicle not found"))
                .delete();
    }

    private static VehicleResponse toResponse(Vehicle vehicle) {
        return new VehicleResponse(vehicle.getId(), vehicle.getLicensePlate(), vehicle.getName(), vehicle.getCreatedAt());
    }
}
