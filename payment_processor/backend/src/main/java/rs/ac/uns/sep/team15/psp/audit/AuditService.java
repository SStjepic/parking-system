package rs.ac.uns.sep.team15.psp.audit;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final PspAuditEventRepository events;
    private final Clock clock;

    @Transactional
    public void record(AuditAction action, UUID actorUserId, String actorEmail, String ipAddress) {
        record(action, actorUserId, actorEmail, ipAddress, null);
    }

    @Transactional
    public void record(AuditAction action, UUID actorUserId, String actorEmail,
                       String ipAddress, UUID resourceId) {
        events.save(new PspAuditEvent(action, actorUserId, actorEmail,
                ipAddress, resourceId, Instant.now(clock)));
    }
}
