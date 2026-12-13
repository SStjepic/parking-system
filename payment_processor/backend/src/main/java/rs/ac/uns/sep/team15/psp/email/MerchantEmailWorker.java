package rs.ac.uns.sep.team15.psp.email;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

@Component
@Slf4j
public class MerchantEmailWorker {

    private final MerchantEmailOutbox outbox;
    private final MerchantEmailSender sender;
    private final int batchSize;

    public MerchantEmailWorker(MerchantEmailOutbox outbox, MerchantEmailSender sender,
                               @Value("${psp.email.batch-size:20}") int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("PSP email batch size must be positive");
        }
        this.outbox = outbox;
        this.sender = sender;
        this.batchSize = batchSize;
    }

    @Scheduled(initialDelayString = "${psp.email.poll-interval-ms:5000}",
            fixedDelayString = "${psp.email.poll-interval-ms:5000}")
    public void run() {
        List<EmailJob> jobs;
        do {
            jobs = outbox.claimBatch(batchSize);
            jobs.forEach(this::process);
        } while (jobs.size() == batchSize);
    }

    private void process(EmailJob job) {
        try {
            sender.sendAccountCreated(job);
        } catch (Exception exception) {
            String safeError = exception.getClass().getSimpleName();
            log.warn("Merchant email job {} failed ({})", job.id(), safeError);
            outbox.markFailed(job.id(), safeError);
            return;
        }
        outbox.markSent(job.id());
    }
}