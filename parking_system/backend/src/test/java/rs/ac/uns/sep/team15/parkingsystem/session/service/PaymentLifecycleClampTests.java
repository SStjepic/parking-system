package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentLifecycleClampTests {

    private static final Instant CREATED = Instant.parse("2027-01-18T16:30:00Z");
    private static final Instant RECEIVED = Instant.parse("2027-01-18T16:40:00Z");

    @Test
    void beforeCreationBecomesCreation() {
        assertThat(PaymentLifecycleService.clamp(CREATED.minusSeconds(1), CREATED, RECEIVED)).isEqualTo(CREATED);
    }

    @Test
    void afterReceiptBecomesReceipt() {
        assertThat(PaymentLifecycleService.clamp(RECEIVED.plusSeconds(1), CREATED, RECEIVED)).isEqualTo(RECEIVED);
    }

    @Test
    void insideStaysAndBoundsAreKept() {
        Instant inside = CREATED.plusSeconds(90);
        assertThat(PaymentLifecycleService.clamp(inside, CREATED, RECEIVED)).isEqualTo(inside);
        assertThat(PaymentLifecycleService.clamp(CREATED, CREATED, RECEIVED)).isEqualTo(CREATED);
        assertThat(PaymentLifecycleService.clamp(RECEIVED, CREATED, RECEIVED)).isEqualTo(RECEIVED);
    }
}
