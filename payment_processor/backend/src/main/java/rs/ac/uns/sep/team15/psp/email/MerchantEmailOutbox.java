package rs.ac.uns.sep.team15.psp.email;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.merchant.Merchant;

@Service
@RequiredArgsConstructor
public class MerchantEmailOutbox {

    private final MerchantEmailRepository repository;
    private final SecretCipher cipher;
    private final Clock clock;

    @Value("${psp.email.lease-seconds:120}")
    private long leaseSeconds;

    @Value("${psp.email.max-attempts:8}")
    private int maxAttempts;

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueAccountCreated(Merchant merchant, String tempPassword,
                                      Instant passwordExpiresAt, Instant now) {
        repository.save(MerchantEmail.accountCreated(merchant.getId(), merchant.getName(),
                merchant.getContactEmail(), cipher.encrypt(tempPassword), passwordExpiresAt, now));
    }

    @Transactional
    public List<EmailJob> claimBatch(int size) {
        Instant now = clock.instant();
        List<MerchantEmail> due = repository.findDueForUpdate(
                MerchantEmailStatus.PENDING, now, PageRequest.of(0, size));
        List<EmailJob> jobs = new ArrayList<>(due.size());
        for (MerchantEmail email : due) {
            email.lease(now, Duration.ofSeconds(leaseSeconds));
            jobs.add(new EmailJob(email.getId(), email.getRecipient(), email.getMerchantName(),
                    cipher.decrypt(email.getTempPasswordEnc()), email.getTempPasswordExpiresAt()));
        }
        return jobs;
    }

    @Transactional
    public void markSent(UUID id) {
        repository.findById(id).ifPresent(email -> email.markSent(clock.instant()));
    }

    @Transactional
    public void markFailed(UUID id, String safeError) {
        repository.findById(id).ifPresent(email -> email.markFailed(clock.instant(), safeError, maxAttempts));
    }
}