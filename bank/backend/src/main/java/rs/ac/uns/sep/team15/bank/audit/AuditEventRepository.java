package rs.ac.uns.sep.team15.bank.audit;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

public interface AuditEventRepository extends Repository<AuditEvent, UUID> {

    AuditEvent save(AuditEvent event);

    Optional<AuditEvent> findById(UUID id);

    List<AuditEvent> findByResourceIdOrderByCreatedAtAsc(String resourceId);

    long count();
}