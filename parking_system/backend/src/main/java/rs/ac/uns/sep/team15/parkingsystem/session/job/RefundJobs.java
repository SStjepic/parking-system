package rs.ac.uns.sep.team15.parkingsystem.session.job;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.InternalServerErrorException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.ServiceUnavailableException;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspClient;
import rs.ac.uns.sep.team15.parkingsystem.session.service.RefundJob;
import rs.ac.uns.sep.team15.parkingsystem.session.service.RefundOutboxService;

@Component
@RequiredArgsConstructor
@Slf4j
public class RefundJobs {

    private final RefundOutboxService outbox;
    private final PspClient pspClient;

    @Scheduled(fixedDelayString = "${parking.refund.poll-interval-ms:2000}")
    void submitRefundRequests() {
        outbox.claimBatch().forEach(this::submit);
    }

    private void submit(RefundJob job) {
        try {
            pspClient.requestRefund(job.merchantOrderId());
            outbox.markSubmitted(job.requestId(), 202);
        } catch (ServiceUnavailableException e) {
            outbox.retry(job.requestId(), null, "PSP temporarily unavailable");
            log.warn("PSP did not accept refund request for order {}; it will be retried", job.merchantOrderId());
        } catch (InternalServerErrorException e) {
            outbox.fail(job.requestId(), null, "PSP rejected the refund request");
        } catch (RuntimeException e) {
            outbox.retry(job.requestId(), null, "Unexpected PSP client failure");
            log.error("Unexpected failure submitting refund request for order {}", job.merchantOrderId());
        }
    }
}