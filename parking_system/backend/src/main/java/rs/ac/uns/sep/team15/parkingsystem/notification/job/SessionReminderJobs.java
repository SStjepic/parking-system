package rs.ac.uns.sep.team15.parkingsystem.notification.job;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.parkingsystem.notification.client.SessionReminderSender;
import rs.ac.uns.sep.team15.parkingsystem.notification.service.ReminderJob;
import rs.ac.uns.sep.team15.parkingsystem.notification.service.SessionReminderOutboxService;

@Component
@Slf4j
public class SessionReminderJobs {

    private final SessionReminderOutboxService outbox;
    private final SessionReminderSender sender;
    private final int batchSize;

    public SessionReminderJobs(SessionReminderOutboxService outbox, SessionReminderSender sender,
                               @Value("${app.notifications.batch-size:20}") int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("app.notifications.batch-size must be positive");
        }
        this.outbox = outbox;
        this.sender = sender;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${app.notifications.poll-interval-ms:5000}")
    public void sendDueReminders() {
        List<ReminderJob> jobs;
        do {
            jobs = outbox.claimBatch(batchSize);
            jobs.forEach(this::send);
        } while (jobs.size() == batchSize);
    }

    private void send(ReminderJob job) {
        if (!outbox.isCurrent(job)) {
            outbox.markStale(job.reminderId());
            return;
        }
        try {
            sender.send(job);
        } catch (Exception exception) {
            String safeError = exception.getClass().getSimpleName();
            outbox.retry(job.reminderId(), safeError);
            log.warn("Session reminder {} delivery failed ({})", job.reminderId(), safeError);
            return;
        }
        outbox.markSent(job.reminderId());
    }
}