package rs.ac.uns.sep.team15.bank.callback.service;

import java.time.Duration;
import java.util.List;

public final class CallbackBackoff {

    private static final List<Duration> STEPS = List.of(
            Duration.ofSeconds(5), Duration.ofSeconds(30), Duration.ofMinutes(2),
            Duration.ofMinutes(10), Duration.ofHours(1));

    private CallbackBackoff() {
    }

    public static Duration delayAfter(int failedAttempts) {
        if (failedAttempts < 1) {
            throw new IllegalArgumentException("failedAttempts must be at least 1");
        }
        return STEPS.get(Math.min(failedAttempts, STEPS.size()) - 1);
    }
}