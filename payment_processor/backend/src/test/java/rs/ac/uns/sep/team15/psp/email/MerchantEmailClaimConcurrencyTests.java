package rs.ac.uns.sep.team15.psp.email;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.psp.merchant.Merchant;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.support.MutableClock;
import rs.ac.uns.sep.team15.psp.support.TestClockConfig;
import rs.ac.uns.sep.team15.psp.user.PspRole;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestClockConfig.class)
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:psp_email_claim;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1")
class MerchantEmailClaimConcurrencyTests {

    private static final Instant NOW = Instant.parse("2027-01-15T10:00:00Z");

    @Autowired
    private MerchantEmailRepository emails;

    @Autowired
    private MerchantEmailOutbox outbox;

    @Autowired
    private MerchantRepository merchants;

    @Autowired
    private PspUserRepository users;

    @Autowired
    private SecretCipher cipher;

    @Autowired
    private MutableClock clock;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void concurrentClaimSkipsRowLockedByAnotherWorker() throws Exception {
        clock.set(NOW);
        PspUser admin = users.saveAndFlush(new PspUser("admin@example.com", "unused",
                PspRole.SUPER_ADMIN, NOW));
        Merchant merchant = merchants.saveAndFlush(
                new Merchant("Merchant", "merchant@example.com", admin.getId(), NOW, null));
        MerchantEmail first = emails.saveAndFlush(MerchantEmail.accountCreated(merchant.getId(),
                merchant.getName(), "first@example.com", cipher.encrypt("first-password"),
                NOW.plusSeconds(72 * 60 * 60), NOW.minusSeconds(1)));
        MerchantEmail second = emails.saveAndFlush(MerchantEmail.accountCreated(merchant.getId(), merchant.getName(),
                "second@example.com", cipher.encrypt("second-password"),
                NOW.plusSeconds(72 * 60 * 60), NOW));

        CountDownLatch firstRowLocked = new CountDownLatch(1);
        CountDownLatch releaseFirstLock = new CountDownLatch(1);
        AtomicReference<UUID> lockedId = new AtomicReference<>();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            var lockedRow = executor.submit(() -> new TransactionTemplate(transactionManager).execute(status -> {
                List<MerchantEmail> due = emails.findDueForUpdate(MerchantEmailStatus.PENDING, NOW,
                        org.springframework.data.domain.PageRequest.of(0, 1));
                lockedId.set(due.getFirst().getId());
                firstRowLocked.countDown();
                try {
                    if (!releaseFirstLock.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to release row lock");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(exception);
                }
                return lockedId.get();
            }));

            assertThat(firstRowLocked.await(5, TimeUnit.SECONDS)).isTrue();
            List<EmailJob> claimed;
            try {
                claimed = outbox.claimBatch(1);
            } finally {
                releaseFirstLock.countDown();
            }

            assertThat(lockedRow.get(5, TimeUnit.SECONDS)).isEqualTo(first.getId());
            assertThat(claimed).noneMatch(job -> job.id().equals(lockedId.get()));

            List<EmailJob> afterUnlock = outbox.claimBatch(2);
            List<UUID> claimedIds = java.util.stream.Stream.concat(claimed.stream(), afterUnlock.stream())
                    .map(EmailJob::id)
                    .toList();
            assertThat(claimedIds).containsExactlyInAnyOrder(first.getId(), second.getId());
        } finally {
            releaseFirstLock.countDown();
            executor.shutdownNow();
        }
    }
}