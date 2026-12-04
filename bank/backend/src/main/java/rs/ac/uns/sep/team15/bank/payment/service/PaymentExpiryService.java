package rs.ac.uns.sep.team15.bank.payment.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.callback.service.CallbackOutboxService;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.model.FailureReason;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;


@Service
public class PaymentExpiryService {

    public record Result(int expired, int abandoned) {
    }

    private static final Logger log = LoggerFactory.getLogger(PaymentExpiryService.class);

    private final BankTransactionRepository transactions;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final Duration abandonedGrace;
    private final int batchSize;
    private final CallbackOutboxService callbacks;

    public PaymentExpiryService(BankTransactionRepository transactions, AuditService audit,CallbackOutboxService callbacks,
                                Clock clock,
                                PlatformTransactionManager transactionManager,
                                @Value("${app.payment.abandoned-attempt-grace-minutes}") long graceMinutes,
                                @Value("${app.payment.expiry-batch-size}") int batchSize) {
        if (graceMinutes < 1 || batchSize < 1) {
            throw new IllegalStateException("Expiry job settings must be positive");
        }
        this.transactions = transactions;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.abandonedGrace = Duration.ofMinutes(graceMinutes);
        this.batchSize = batchSize;
        this.callbacks = callbacks;
    }

    public Result run() {
        Instant now = clock.instant();
        return new Result(expireUnusedForms(now), failAbandonedAttempts(now));
    }

    private int expireUnusedForms(Instant now) {
        int expired = 0;
        List<UUID> ids = transactions.findUnusedExpiredIds(now, BankTransactionStatus.CREATED, PageRequest.of(0, batchSize));
        for (UUID id : ids) {
            try {
                Integer rows = tx.execute(status -> {
                    int updated = transactions.expireOne(id, now, BankTransactionStatus.CREATED, BankTransactionStatus.EXPIRED,
                            FailureReason.FORM_EXPIRED);
                    if (updated == 1) {
                        audit.record(AuditActor.system(), AuditAction.PAYMENT_EXPIRED, id.toString());
                        callbacks.enqueue(transactions.findById(id).orElseThrow());
                    }
                    return updated;
                });
                if (rows != null && rows == 1) {
                    expired++;
                }
            } catch (RuntimeException e) {
                log.error("Could not expire transaction {}", id, e);
            }
        }
        return expired;
    }

    private int failAbandonedAttempts(Instant now) {
        int abandoned = 0;
        Instant cutoff = now.minus(abandonedGrace);
        List<UUID> ids = transactions.findAbandonedIds(cutoff, BankTransactionStatus.CREATED, PageRequest.of(0, batchSize));
        for (UUID id : ids) {
            try {
                Integer rows = tx.execute(status -> {
                    int updated = transactions.failAbandonedOne(id, now, cutoff, BankTransactionStatus.CREATED,
                            BankTransactionStatus.FAILED, FailureReason.INTERNAL_ERROR);
                    if (updated == 1) {
                        audit.record(AuditActor.system(), AuditAction.PAYMENT_FAILED, id.toString());
                        callbacks.enqueue(transactions.findById(id).orElseThrow());
                    }
                    return updated;
                });
                if (rows != null && rows == 1) {
                    abandoned++;
                }
            } catch (RuntimeException e) {
                log.error("Could not close abandoned transaction {}", id, e);
            }
        }
        return abandoned;
    }
}