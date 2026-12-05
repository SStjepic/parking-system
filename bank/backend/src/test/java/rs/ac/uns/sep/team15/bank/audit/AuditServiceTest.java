package rs.ac.uns.sep.team15.bank.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.model.AuditEvent;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;

@SpringBootTest
@ActiveProfiles("test")
class AuditServiceTest {

    @Autowired
    AuditService audit;
    @Autowired
    AuditEventRepository repository;
    @Autowired PlatformTransactionManager transactionManager;

    private String resource() {
        return "res-" + UUID.randomUUID();
    }

    @Test
    void recordOutsideTransactionIsPersisted() {
        String resource = resource();
        audit.record(AuditActor.system(), AuditAction.PAYMENT_INITIATED, resource);

        List<AuditEvent> events = repository.findByResourceIdOrderByCreatedAtAsc(resource);
        assertEquals(1, events.size());
        assertEquals("system", events.get(0).getActorId());
        assertEquals(AuditAction.PAYMENT_INITIATED, events.get(0).getAction());
    }

    @Test
    void joinedRecordIsRolledBackWithBusinessTransaction() {
        String resource = resource();
        TransactionTemplate template = new TransactionTemplate(transactionManager);

        assertThrows(IllegalStateException.class, () -> template.executeWithoutResult(status -> {
            audit.record(AuditActor.system(), AuditAction.PAYMENT_FAILED, resource);
            throw new IllegalStateException("boom");
        }));

        assertTrue(repository.findByResourceIdOrderByCreatedAtAsc(resource).isEmpty());
    }

    @Test
    void independentRecordSurvivesRollback() {
        String resource = resource();
        TransactionTemplate template = new TransactionTemplate(transactionManager);

        assertThrows(IllegalStateException.class, () -> template.executeWithoutResult(status -> {
            audit.recordInNewTransaction(AuditActor.system(), AuditAction.AUTH_FAILED, resource);
            throw new IllegalStateException("boom");
        }));

        assertEquals(1, repository.findByResourceIdOrderByCreatedAtAsc(resource).size());
    }

    @Test
    void cardLikeResourceIsStoredMasked() {
        audit.record(AuditActor.system(), AuditAction.CARD_SUBMITTED, "4111111111111111");
        assertEquals(1, repository.findByResourceIdOrderByCreatedAtAsc("**** **** **** 1111")
                .stream().filter(e -> e.getAction() == AuditAction.CARD_SUBMITTED).count());
    }
}