package rs.ac.uns.sep.team15.parkingsystem.vehicle;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class VehicleRepositoryTests {

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private UserRepository users;

    @Test
    void deletedVehicleStillLoadsById() {
        UUID userId = TestUsers.create(users).id();
        Vehicle vehicle = new Vehicle(userId, "NS123AB", "Car", Instant.parse("2027-01-15T10:00:00Z"));
        vehicle.delete();
        UUID id = vehicles.saveAndFlush(vehicle).getId();

        assertThat(vehicles.findById(id)).hasValueSatisfying(found -> {
            assertThat(found.isDeleted()).isTrue();
            assertThat(found.getLicensePlate()).isEqualTo("NS123AB");
        });
        assertThat(vehicles.findByIdAndUserIdAndDeletedFalse(id, userId)).isEmpty();
        assertThat(vehicles.findByUserIdAndDeletedFalseOrderByLicensePlate(userId)).isEmpty();
        assertThat(vehicles.findByUserIdAndLicensePlate(userId, "NS123AB")).isPresent();
    }
}
