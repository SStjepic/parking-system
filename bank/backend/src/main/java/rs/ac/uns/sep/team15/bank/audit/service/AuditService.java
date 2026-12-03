package rs.ac.uns.sep.team15.bank.audit.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.model.AuditEvent;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;

@Service
public class AuditService {

    private final AuditEventRepository repository;
    private final ClientIpResolver ipResolver;

    public AuditService(AuditEventRepository repository, ClientIpResolver ipResolver) {
        this.repository = repository;
        this.ipResolver = ipResolver;
    }

    @Transactional
    public void record(String actorId, AuditAction action, String resourceId) {
        save(actorId, action, resourceId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordInNewTransaction(String actorId, AuditAction action, String resourceId) {
        save(actorId, action, resourceId);
    }

    private void save(String actorId, AuditAction action, String resourceId) {
        AuditEvent event = new AuditEvent();
        event.setActorId(AuditSanitizer.actor(actorId));
        event.setAction(action);
        event.setResourceId(AuditSanitizer.resource(resourceId));
        event.setIpAddress(ipResolver.resolve());
        repository.save(event);
    }
}