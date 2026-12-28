package rs.ac.uns.sep.team15.parkingsystem.notification.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import rs.ac.uns.sep.team15.parkingsystem.notification.model.SessionReminder;
import rs.ac.uns.sep.team15.parkingsystem.notification.model.SessionReminderStatus;

public interface SessionReminderRepository extends JpaRepository<SessionReminder, UUID> {

    boolean existsBySessionIdAndEndTimeSnapshot(UUID sessionId, Instant endTimeSnapshot);

    Optional<SessionReminder> findBySessionIdAndEndTimeSnapshot(UUID sessionId, Instant endTimeSnapshot);

    @Query("select reminder.id from SessionReminder reminder where reminder.status = :status"
            + " and reminder.dueAt <= :now and reminder.nextAttemptAt <= :now order by reminder.dueAt")
    List<UUID> findDueIds(@Param("status") SessionReminderStatus status, @Param("now") Instant now,
                          Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select reminder from SessionReminder reminder where reminder.id in :ids and reminder.status = :status"
            + " and reminder.dueAt <= :now and reminder.nextAttemptAt <= :now")
    List<SessionReminder> lockDue(@Param("ids") Collection<UUID> ids,
                                  @Param("status") SessionReminderStatus status,
                                  @Param("now") Instant now);
}