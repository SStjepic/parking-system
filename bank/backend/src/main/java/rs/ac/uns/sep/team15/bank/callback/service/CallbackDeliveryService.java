package rs.ac.uns.sep.team15.bank.callback.service;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import rs.ac.uns.sep.team15.bank.auth.signature.PspSignature;
import rs.ac.uns.sep.team15.bank.callback.model.CallbackOutbox;
import rs.ac.uns.sep.team15.bank.callback.model.OutboxStatus;
import rs.ac.uns.sep.team15.bank.callback.repository.CallbackOutboxRepository;
import rs.ac.uns.sep.team15.bank.callback.transport.CallbackTransport;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;


@Service
public class CallbackDeliveryService {

    public record Result(int delivered, int retried, int failed) {
    }

    private record Prepared(UUID transactionId, String merchantId, String url, byte[] key,
                            String eventId, String payload, int attempts) {
    }

    private record Outcome(boolean success, String error) {
    }

    private static final Logger log = LoggerFactory.getLogger(CallbackDeliveryService.class);
    private static final int MAX_ERROR_LENGTH = 255;

    private final CallbackOutboxRepository outbox;
    private final EncryptionService encryption;
    private final AuditService audit;
    private final CallbackTransport transport;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final int batchSize;
    private final int maxAttempts;
    private final Duration lease;

    public CallbackDeliveryService(CallbackOutboxRepository outbox, EncryptionService encryption,
                                   AuditService audit, CallbackTransport transport, Clock clock,
                                   PlatformTransactionManager transactionManager,
                                   @Value("${app.callback.batch-size}") int batchSize,
                                   @Value("${app.callback.max-attempts}") int maxAttempts,
                                   @Value("${app.callback.lease-seconds}") long leaseSeconds) {
        if (batchSize < 1 || maxAttempts < 1 || leaseSeconds < 1) {
            throw new IllegalStateException("Callback settings must be positive");
        }
        this.outbox = outbox;
        this.encryption = encryption;
        this.audit = audit;
        this.transport = transport;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
        this.lease = Duration.ofSeconds(leaseSeconds);
    }

    public Result deliverDue() {
        Instant now = clock.instant();
        List<UUID> ids = outbox.findDueIds(now, OutboxStatus.PENDING, PageRequest.of(0, batchSize));
        int delivered = 0;
        int retried = 0;
        int failed = 0;
        for (UUID id : ids) {
            try {
                String outcome = deliverOne(id, now);
                if ("DELIVERED".equals(outcome)) {
                    delivered++;
                } else if ("RETRY".equals(outcome)) {
                    retried++;
                } else if ("FAILED".equals(outcome)) {
                    failed++;
                }
            } catch (RuntimeException e) {
                log.error("Delivering callback event {} failed unexpectedly", id, e);
            }
        }
        return new Result(delivered, retried, failed);
    }

    private String deliverOne(UUID id, Instant now) {
        Integer claimed = tx.execute(status -> outbox.claim(id, now, now.plus(lease), OutboxStatus.PENDING));
        if (claimed == null || claimed == 0) {
            return null;
        }
        Prepared prepared = tx.execute(status -> prepare(id));
        if (prepared == null) {
            return null;
        }
        Outcome outcome = send(prepared);
        return tx.execute(status -> finish(prepared, outcome));
    }

    private Prepared prepare(UUID id) {
        CallbackOutbox event = outbox.findById(id).orElse(null);
        if (event == null || event.getStatus() != OutboxStatus.PENDING) {
            return null;
        }
        BankTransaction transaction = event.getTransaction();
        Merchant merchant = transaction.getMerchant();
        byte[] key;
        try {
            key = Base64.getDecoder().decode(encryption.decrypt(EncryptionPurpose.MERCHANT_HMAC_KEY,
                    merchant.getPspMerchantId(), merchant.getHmacKeyCiphertext()));
        } catch (RuntimeException e) {
            key = null;
        }
        return new Prepared(transaction.getId(), merchant.getPspMerchantId(), merchant.getCallbackUrl(), key,
                event.getEventId(), event.getPayload(), event.getAttempts());
    }

    private Outcome send(Prepared prepared) {
        if (prepared.key() == null) {
            return new Outcome(false, "KEY_UNREADABLE");
        }
        try {
            byte[] body = prepared.payload().getBytes(StandardCharsets.UTF_8);
            String timestamp = String.valueOf(clock.instant().getEpochSecond());
            String signature = PspSignature.sign(prepared.key(), timestamp, "POST", target(prepared.url()), body);

            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Content-Type", "application/json");
            headers.put("X-Merchant-Id", prepared.merchantId());
            headers.put("X-Timestamp", timestamp);
            headers.put("X-Signature", signature);
            headers.put("X-Event-Id", prepared.eventId());

            int status = transport.post(prepared.url(), headers, prepared.payload());
            return status >= 200 && status < 300 ? new Outcome(true, null) : new Outcome(false, "HTTP " + status);
        } catch (IOException | RuntimeException e) {
            return new Outcome(false, e.getClass().getSimpleName());
        }
    }

    private String finish(Prepared prepared, Outcome outcome) {
        String transactionId = prepared.transactionId().toString();
        UUID eventKey = outbox.findByEventId(prepared.eventId()).map(CallbackOutbox::getId).orElse(null);
        if (eventKey == null) {
            return null;
        }
        if (outcome.success()) {
            if (outbox.markDelivered(eventKey, OutboxStatus.PENDING, OutboxStatus.DELIVERED) == 1) {
                audit.record(AuditActor.system(), AuditAction.CALLBACK_SENT, transactionId);
                return "DELIVERED";
            }
            return null;
        }
        String error = truncate(outcome.error());
        if (prepared.attempts() >= maxAttempts) {
            if (outbox.markFailed(eventKey, error, OutboxStatus.PENDING, OutboxStatus.FAILED) == 1) {
                audit.record(AuditActor.system(), AuditAction.CALLBACK_FAILED, transactionId);
                return "FAILED";
            }
            return null;
        }
        Instant next = clock.instant().plus(CallbackBackoff.delayAfter(prepared.attempts()));
        return outbox.markRetry(eventKey, next, error, OutboxStatus.PENDING) == 1 ? "RETRY" : null;
    }

    static String target(String url) {
        URI uri = URI.create(url);
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        return uri.getRawQuery() == null ? path : path + "?" + uri.getRawQuery();
    }

    private static String truncate(String value) {
        return value.length() > MAX_ERROR_LENGTH ? value.substring(0, MAX_ERROR_LENGTH) : value;
    }
}