package rs.ac.uns.sep.team15.parkingsystem.session.job;

import java.util.concurrent.TimeUnit;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.session.service.SessionJobService;

/** {@code fixedDelay}: a slow run is never overlapped by the next one. The first run is at startup. */
@Component
@RequiredArgsConstructor
public class SessionJobs {

    private final SessionJobService jobs;

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    void cancelAbandonedOrders() {
        jobs.cancelAbandonedOrders();
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    void expireEndedSessions() {
        jobs.expireEndedSessions();
    }
}
