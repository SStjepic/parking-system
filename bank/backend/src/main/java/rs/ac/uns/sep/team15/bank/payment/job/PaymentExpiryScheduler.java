package rs.ac.uns.sep.team15.bank.payment.job;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import rs.ac.uns.sep.team15.bank.payment.service.PaymentExpiryService;

@Component
@ConditionalOnProperty(name = "app.payment.expiry-job-enabled", havingValue = "true", matchIfMissing = true)
public class PaymentExpiryScheduler {

    private static final Logger log = LoggerFactory.getLogger(PaymentExpiryScheduler.class);

    private final PaymentExpiryService service;

    public PaymentExpiryScheduler(PaymentExpiryService service) {
        this.service = service;
    }

    @Scheduled(initialDelay = 15_000, fixedDelayString = "${app.payment.expiry-job-interval-ms}")
    public void run() {
        try {
            PaymentExpiryService.Result result = service.run();
            if (result.expired() > 0 || result.abandoned() > 0) {
                log.info("Payment cleanup: {} forms expired, {} abandoned attempts closed",
                        result.expired(), result.abandoned());
            }
        } catch (RuntimeException e) {
            log.error("Payment cleanup failed", e);
        }
    }
}