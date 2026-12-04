package rs.ac.uns.sep.team15.bank.callback.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class CallbackBackoffTest {

    @Test
    void delaysGrowAndThenStayAtOneHour() {
        assertEquals(Duration.ofSeconds(5), CallbackBackoff.delayAfter(1));
        assertEquals(Duration.ofSeconds(30), CallbackBackoff.delayAfter(2));
        assertEquals(Duration.ofMinutes(2), CallbackBackoff.delayAfter(3));
        assertEquals(Duration.ofMinutes(10), CallbackBackoff.delayAfter(4));
        assertEquals(Duration.ofHours(1), CallbackBackoff.delayAfter(5));
        assertEquals(Duration.ofHours(1), CallbackBackoff.delayAfter(9));
    }

    @Test
    void zeroFailuresIsNotAValidInput() {
        assertThrows(IllegalArgumentException.class, () -> CallbackBackoff.delayAfter(0));
    }
}