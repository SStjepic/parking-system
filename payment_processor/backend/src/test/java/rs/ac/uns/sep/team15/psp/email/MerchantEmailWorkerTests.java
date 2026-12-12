package rs.ac.uns.sep.team15.psp.email;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MerchantEmailWorkerTests {

    private static final EmailJob JOB = new EmailJob(UUID.randomUUID(), "merchant@example.com",
            "Merchant", "TempPassword1234", Instant.parse("2027-01-18T10:00:00Z"));

    @Test
    void marksJobSentAfterSuccessfulDelivery() {
        RecordingOutbox outbox = new RecordingOutbox(List.of(List.of(JOB)));
        MerchantEmailSender sender = new MerchantEmailSender(null) {
            @Override
            public void sendAccountCreated(EmailJob job) {
                assertThat(job).isEqualTo(JOB);
            }
        };

        new MerchantEmailWorker(outbox, sender, 1).run();

        assertThat(outbox.sentId).isEqualTo(JOB.id());
        assertThat(outbox.failedId).isNull();
        assertThat(outbox.claims).isEqualTo(2);
    }

    @Test
    void recordsOnlySafeFailureDetailsAndSchedulesRetry() {
        RecordingOutbox outbox = new RecordingOutbox(List.of(List.of(JOB)));
        MerchantEmailSender sender = new MerchantEmailSender(null) {
            @Override
            public void sendAccountCreated(EmailJob job) {
                throw new IllegalStateException(job.tempPassword());
            }
        };

        new MerchantEmailWorker(outbox, sender, 1).run();

        assertThat(outbox.failedId).isEqualTo(JOB.id());
        assertThat(outbox.failure).isEqualTo("IllegalStateException");
        assertThat(outbox.failure).doesNotContain(JOB.tempPassword());
        assertThat(outbox.sentId).isNull();
    }

    private static class RecordingOutbox extends MerchantEmailOutbox {

        private final List<List<EmailJob>> batches;
        private int claims;
        private UUID sentId;
        private UUID failedId;
        private String failure;

        RecordingOutbox(List<List<EmailJob>> batches) {
            super(null, null, null);
            this.batches = batches;
        }

        @Override
        public List<EmailJob> claimBatch(int size) {
            int batchIndex = claims++;
            return batchIndex < batches.size() ? batches.get(batchIndex) : List.of();
        }

        @Override
        public void markSent(UUID id) {
            sentId = id;
        }

        @Override
        public void markFailed(UUID id, String safeError) {
            failedId = id;
            failure = safeError;
        }
    }
}