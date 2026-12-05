package rs.ac.uns.sep.team15.parkingsystem.support;

import java.time.Instant;
import java.util.UUID;

import rs.ac.uns.sep.team15.parkingsystem.vehicle.Vehicle;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.VehicleRepository;

public final class TestVehicles {

    private TestVehicles() {
    }

    public static UUID create(VehicleRepository vehicles, UUID userId) {
        String plate = "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        return vehicles.save(new Vehicle(userId, plate, null, Instant.EPOCH)).getId();
    }
}
