package rs.ac.uns.sep.team15.parkingsystem.audit;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditEventRepository events;
    private final Clock clock;

    @Transactional
    public void record(AuditAction action, UUID actorUserId, String actorEmail, String ipAddress) {
        events.save(new AuditEvent(action, actorUserId, actorEmail, ipAddress, Instant.now(clock)));
    }
}
