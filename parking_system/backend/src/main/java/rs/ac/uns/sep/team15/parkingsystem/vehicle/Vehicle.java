package rs.ac.uns.sep.team15.parkingsystem.vehicle;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "vehicles")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Vehicle {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "license_plate", nullable = false, updatable = false, length = LicensePlates.MAX_LENGTH)
    private String licensePlate;

    @Column(length = 50)
    private String name;

    @Column(nullable = false)
    private boolean deleted;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Vehicle(UUID userId, String licensePlate, String name, Instant createdAt) {
        this.userId = userId;
        this.licensePlate = licensePlate;
        this.name = name;
        this.createdAt = createdAt;
    }

    public void delete() {
        deleted = true;
    }

    /**
     * Keeps the ID, so sessions and the overlap rule still see the same vehicle.
     */
    public void restore(String name) {
        deleted = false;
        this.name = name;
    }
}
