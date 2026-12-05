package rs.ac.uns.sep.team15.parkingsystem.vehicle.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.LicensePlates;

public record CreateVehicleRequest(
        @NotNull @Size(min = LicensePlates.MIN_LENGTH, max = LicensePlates.MAX_LENGTH) String licensePlate,
        @Size(max = 50) String name) {

    public CreateVehicleRequest {
        licensePlate = LicensePlates.normalize(licensePlate);
        name = name == null || name.isBlank() ? null : name.trim();
    }
}
