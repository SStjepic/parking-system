package rs.ac.uns.sep.team15.parkingsystem.session.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;
import rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus;

public interface ParkingSessionRepository extends JpaRepository<ParkingSession, UUID> {

    /** ADR 0010: a session is active only while {@code status = ACTIVE} and {@code endTime > now}. */
    boolean existsByVehicleIdAndStatusAndEndTimeAfter(UUID vehicleId, SessionStatus status, Instant now);

    /** ADR 0028: another session of the vehicle held paid time in {@code [start, end)}. */
    @Query("""
            select count(s) > 0 from ParkingSession s
            where s.vehicle.id = :vehicleId
              and s.status in (rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus.ACTIVE,
                               rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus.EXPIRED)
              and s.startTime < :end and s.endTime > :start
            """)
    boolean existsOverlap(UUID vehicleId, Instant start, Instant end);

    @Query("select s.id from ParkingSession s where s.status = :status and s.endTime <= :now")
    List<UUID> findIdsEndedBy(SessionStatus status, Instant now);

    @EntityGraph(attributePaths = {"zone", "vehicle"})
    List<ParkingSession> findByUserIdAndStatusAndEndTimeAfterOrderByEndTimeAsc(UUID userId, SessionStatus status,
                                                                                Instant now);

    /** Sessions that held paid time and ended. Never-started ones (cancelled, pending) aren't history. */
    @EntityGraph(attributePaths = {"zone", "vehicle"})
    @Query(value = """
            select s from ParkingSession s
            where s.user.id = :userId
              and s.status in (rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus.ACTIVE,
                               rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus.EXPIRED)
              and s.endTime <= :now
            """, countQuery = """
            select count(s) from ParkingSession s
            where s.user.id = :userId
              and s.status in (rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus.ACTIVE,
                               rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus.EXPIRED)
              and s.endTime <= :now
            """)
    Page<ParkingSession> findHistory(UUID userId, Instant now, Pageable pageable);

    @EntityGraph(attributePaths = {"zone", "vehicle"})
    Optional<ParkingSession> findByIdAndUserId(UUID id, UUID userId);

    @EntityGraph(attributePaths = {"user", "zone", "vehicle"})
    @Query("select s from ParkingSession s where s.id in :ids")
    List<ParkingSession> findAllWithReminderDetails(Collection<UUID> ids);

    @Query("select s.vehicle.id from ParkingSession s where s.id = :id and s.user.id = :userId")
    Optional<UUID> findVehicleIdByIdAndUserId(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"zone", "zone.tariffs"})
    Optional<ParkingSession> findLockedByIdAndUserId(UUID id, UUID userId);
}
