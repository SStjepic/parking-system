package rs.ac.uns.sep.team15.bank.callback.job;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import rs.ac.uns.sep.team15.bank.callback.service.CallbackDeliveryService;

@Component
@ConditionalOnProperty(name = "app.callback.enabled", havingValue = "true", matchIfMissing = true)
public class CallbackScheduler {

    private static final Logger log = LoggerFactory.getLogger(CallbackScheduler.class);

    private final CallbackDeliveryService delivery;

    public CallbackScheduler(CallbackDeliveryService delivery) {
        this.delivery = delivery;
    }

    @Scheduled(initialDelay = 10_000, fixedDelayString = "${app.callback.interval-ms}")
    public void run() {
        try {
            CallbackDeliveryService.Result result = delivery.deliverDue();
            if (result.delivered() > 0 || result.retried() > 0 || result.failed() > 0) {
                log.info("Callbacks: {} delivered, {} to retry, {} given up", result.delivered(),
                        result.retried(), result.failed());
            }
        } catch (RuntimeException e) {
            log.error("Callback delivery run failed", e);
        }
    }
}