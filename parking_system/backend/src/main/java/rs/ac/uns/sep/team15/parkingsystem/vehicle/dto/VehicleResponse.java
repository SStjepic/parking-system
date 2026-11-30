package rs.ac.uns.sep.team15.parkingsystem.vehicle.dto;

import java.time.Instant;
import java.util.UUID;

public record VehicleResponse(UUID id, String licensePlate, String name, Instant createdAt) {
}
