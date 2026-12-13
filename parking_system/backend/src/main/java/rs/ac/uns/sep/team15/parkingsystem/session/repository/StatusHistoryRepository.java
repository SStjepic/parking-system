package rs.ac.uns.sep.team15.parkingsystem.session.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.sep.team15.parkingsystem.session.model.StatusHistory;

public interface StatusHistoryRepository extends JpaRepository<StatusHistory, UUID> {

    List<StatusHistory> findByEntityTypeAndEntityIdOrderByChangedAtAscIdAsc(String entityType, UUID entityId);
}
