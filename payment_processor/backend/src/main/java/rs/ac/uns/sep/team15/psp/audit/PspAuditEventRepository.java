package rs.ac.uns.sep.team15.psp.audit;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PspAuditEventRepository extends JpaRepository<PspAuditEvent, UUID> {
}
