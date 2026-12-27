package rs.ac.uns.sep.team15.parkingsystem.session.job;

import java.util.concurrent.TimeUnit;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import rs.ac.uns.sep.team15.parkingsystem.session.service.PaymentReconciliationService;

@Component
@RequiredArgsConstructor
public class PaymentReconciliationJob {
    private final PaymentReconciliationService payments;

    @Scheduled(initialDelay = 1, fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    void reconcile() {
        payments.reconcile();
    }
}
