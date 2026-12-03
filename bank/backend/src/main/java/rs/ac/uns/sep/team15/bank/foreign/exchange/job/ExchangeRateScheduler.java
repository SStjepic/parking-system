package rs.ac.uns.sep.team15.bank.foreign.exchange.job;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import rs.ac.uns.sep.team15.bank.foreign.exchange.service.ExchangeRateRefreshService;

@Component
@ConditionalOnProperty(name = "app.fx.refresh-enabled", havingValue = "true", matchIfMissing = true)
public class ExchangeRateScheduler {

    private static final Logger log = LoggerFactory.getLogger(ExchangeRateScheduler.class);

    private final ExchangeRateRefreshService refreshService;

    public ExchangeRateScheduler(ExchangeRateRefreshService refreshService) {
        this.refreshService = refreshService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void refreshOnStartup() {
        run("startup");
    }

    @Scheduled(cron = "${app.fx.refresh-cron}", zone = "${app.fx.refresh-zone}")
    public void refreshDaily() {
        run("daily schedule");
    }

    private void run(String trigger) {
        try {
            log.info("Refreshing exchange rates ({})", trigger);
            refreshService.refresh();
        } catch (RuntimeException e) {
            log.error("Exchange rate refresh failed ({})", trigger, e);
        }
    }
}
