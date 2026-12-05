package rs.ac.uns.sep.team15.bank.callback.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.repository.AuditEventRepository;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.auth.signature.PspSignature;
import rs.ac.uns.sep.team15.bank.callback.model.CallbackOutbox;
import rs.ac.uns.sep.team15.bank.callback.model.OutboxStatus;
import rs.ac.uns.sep.team15.bank.callback.repository.CallbackOutboxRepository;
import rs.ac.uns.sep.team15.bank.callback.transport.CallbackTransport;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentResponse;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;

@SpringBootTest
@ActiveProfiles("test")
class CallbackDeliveryServiceTest {

    private static final String BODY = "{\"status\":\"RESERVED\"}";

    private static final class MovableClock extends Clock {
        private volatile Instant now = Instant.parse("2026-11-25T10:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private record Sent(String url, Map<String, String> headers, String body) {
    }

    private static final class FakeTransport implements CallbackTransport {
        final List<Sent> sent = new CopyOnWriteArrayList<>();
        volatile int status = 200;
        volatile boolean unreachable = false;

        @Override
        public int post(String url, Map<String, String> headers, String body) throws IOException {
            sent.add(new Sent(url, headers, body));
            if (unreachable) {
                throw new IOException("connection refused");
            }
            return status;
        }

        List<Sent> sentTo(String merchantId) {
            return sent.stream().filter(s -> merchantId.equals(s.headers().get("X-Merchant-Id"))).toList();
        }
    }

    @Autowired CallbackOutboxRepository outbox;
    @Autowired EncryptionService encryption;
    @Autowired AuditService auditService;
    @Autowired AuditEventRepository audit;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired PaymentFixtures fixtures;
    @Autowired MerchantRepository merchants;
    @Autowired BankTransactionRepository transactions;

    private MovableClock clock;
    private FakeTransport transport;
    private byte[] key;
    private Merchant psp;
    private String sellerTaxId;

    @BeforeEach
    void setUp() {
        outbox.deleteAll();
        clock = new MovableClock();
        transport = new FakeTransport();
        key = new byte[32];
        new SecureRandom().nextBytes(key);
        psp = fixtures.psp(key);
        sellerTaxId = fixtures.legalEntity();
    }

    private CallbackDeliveryService service(int maxAttempts) {
        return new CallbackDeliveryService(outbox, encryption, auditService, transport, clock,
                transactionManager, 50, maxAttempts, 60);
    }

    private CallbackOutbox event() {
        InitPaymentResponse payment = fixtures.payment(psp, sellerTaxId, PaymentFixtures.stan(), "10.00");
        BankTransaction transaction = transactions.findByPaymentId(payment.paymentId()).orElseThrow();
        CallbackOutbox event = new CallbackOutbox();
        event.setTransaction(transaction);
        event.setEventId(UUID.randomUUID().toString());
        event.setPayload(BODY);
        event.setStatus(OutboxStatus.PENDING);
        event.setNextAttemptAt(clock.instant());
        return outbox.saveAndFlush(event);
    }

    private CallbackOutbox reload(CallbackOutbox event) {
        return outbox.findById(event.getId()).orElseThrow();
    }

    @Test
    void aSuccessfulDeliveryIsSignedAndMarkedDelivered() {
        CallbackOutbox event = event();

        CallbackDeliveryService.Result result = service(10).deliverDue();

        assertEquals(1, result.delivered());
        CallbackOutbox stored = reload(event);
        assertEquals(OutboxStatus.DELIVERED, stored.getStatus());
        assertEquals(1, stored.getAttempts());

        Sent sent = transport.sentTo(psp.getPspMerchantId()).get(0);
        assertEquals("http://payment-processor-backend:8083/api/bank/callback", sent.url());
        assertEquals(BODY, sent.body());
        assertEquals(event.getEventId(), sent.headers().get("X-Event-Id"));
        assertEquals("application/json", sent.headers().get("Content-Type"));
        assertTrue(PspSignature.verify(key, sent.headers().get("X-Timestamp"), "POST", "/api/bank/callback",
                BODY.getBytes(StandardCharsets.UTF_8), sent.headers().get("X-Signature")));

        String transactionId = event.getTransaction().getId().toString();
        assertTrue(audit.findByResourceIdOrderByCreatedAtAsc(transactionId).stream()
                .anyMatch(e -> e.getAction() == AuditAction.CALLBACK_SENT));
    }

    @Test
    void aFailedDeliveryIsRetriedWithGrowingPauses() {
        CallbackOutbox event = event();
        transport.status = 503;
        CallbackDeliveryService service = service(10);

        assertEquals(1, service.deliverDue().retried());
        CallbackOutbox first = reload(event);
        assertEquals(OutboxStatus.PENDING, first.getStatus());
        assertEquals(1, first.getAttempts());
        assertEquals("HTTP 503", first.getLastError());
        assertEquals(clock.instant().plusSeconds(5), first.getNextAttemptAt());

        service.deliverDue();
        assertEquals(1, transport.sentTo(psp.getPspMerchantId()).size());

        clock.advance(Duration.ofSeconds(6));
        service.deliverDue();
        CallbackOutbox second = reload(event);
        assertEquals(2, second.getAttempts());
        assertEquals(clock.instant().plusSeconds(30), second.getNextAttemptAt());

        transport.status = 200;
        clock.advance(Duration.ofSeconds(31));
        assertEquals(1, service.deliverDue().delivered());
        assertEquals(OutboxStatus.DELIVERED, reload(event).getStatus());
        assertEquals(3, reload(event).getAttempts());
    }

    @Test
    void anUnreachablePspIsRetriedToo() {
        CallbackOutbox event = event();
        transport.unreachable = true;

        service(10).deliverDue();

        CallbackOutbox stored = reload(event);
        assertEquals(OutboxStatus.PENDING, stored.getStatus());
        assertEquals("IOException", stored.getLastError());
    }

    @Test
    void theEventIsGivenUpAfterTheLastAttempt() {
        CallbackOutbox event = event();
        transport.status = 500;
        CallbackDeliveryService service = service(2);

        service.deliverDue();
        clock.advance(Duration.ofSeconds(6));
        CallbackDeliveryService.Result last = service.deliverDue();

        assertEquals(1, last.failed());
        assertEquals(OutboxStatus.FAILED, reload(event).getStatus());
        assertTrue(audit.findByResourceIdOrderByCreatedAtAsc(event.getTransaction().getId().toString()).stream()
                .anyMatch(e -> e.getAction() == AuditAction.CALLBACK_FAILED));

        clock.advance(Duration.ofHours(2));
        service.deliverDue();
        assertEquals(2, transport.sentTo(psp.getPspMerchantId()).size());
    }

    @Test
    void aDeliveredEventIsNeverSentAgain() {
        event();
        CallbackDeliveryService service = service(10);
        service.deliverDue();
        clock.advance(Duration.ofHours(3));
        service.deliverDue();
        assertEquals(1, transport.sentTo(psp.getPspMerchantId()).size());
    }

    @Test
    void anEventTakenByAnotherWorkerIsLeftAloneUntilTheLeaseEnds() {
        CallbackOutbox event = event();
        Integer claimed = new TransactionTemplate(transactionManager).execute(status -> outbox.claim(
                event.getId(), clock.instant(), clock.instant().plusSeconds(60), OutboxStatus.PENDING));
        assertEquals(1, claimed);

        service(10).deliverDue();
        assertEquals(0, transport.sentTo(psp.getPspMerchantId()).size());

        clock.advance(Duration.ofSeconds(61));
        service(10).deliverDue();
        assertEquals(1, transport.sentTo(psp.getPspMerchantId()).size());
        assertEquals(OutboxStatus.DELIVERED, reload(event).getStatus());
    }

    @Test
    void parallelWorkersDeliverEveryEventOnce() throws Exception {
        List<CallbackOutbox> events = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            events.add(event());
        }

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            futures.add(executor.submit(() -> {
                go.await();
                return service(10).deliverDue();
            }));
        }
        go.countDown();
        for (Future<?> future : futures) {
            future.get();
        }
        executor.shutdown();

        List<Sent> sent = transport.sentTo(psp.getPspMerchantId());
        assertEquals(3, sent.size());
        assertEquals(3, sent.stream().map(s -> s.headers().get("X-Event-Id")).distinct().count());
        for (CallbackOutbox event : events) {
            assertEquals(OutboxStatus.DELIVERED, reload(event).getStatus());
        }
    }

    @Test
    void anUnreadableKeyNeverSendsAnythingAndIsRetried() {
        CallbackOutbox event = event();
        psp.setHmacKeyCiphertext("v1:broken:broken");
        merchants.saveAndFlush(psp);

        service(10).deliverDue();

        assertEquals(0, transport.sentTo(psp.getPspMerchantId()).size());
        CallbackOutbox stored = reload(event);
        assertEquals(OutboxStatus.PENDING, stored.getStatus());
        assertEquals("KEY_UNREADABLE", stored.getLastError());
    }

    @Test
    void theSignedPathIncludesTheQueryString() {
        assertEquals("/api/bank/callback", CallbackDeliveryService.target("http://psp:8083/api/bank/callback"));
        assertEquals("/cb?source=bank", CallbackDeliveryService.target("https://psp.example.com/cb?source=bank"));
        assertEquals("/", CallbackDeliveryService.target("http://psp:8083"));
    }
}