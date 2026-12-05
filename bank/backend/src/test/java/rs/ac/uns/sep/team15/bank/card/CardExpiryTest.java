package rs.ac.uns.sep.team15.bank.card;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.card.validation.CardExpiry;

class CardExpiryTest {

    private static final YearMonth NOW = YearMonth.of(2026, 11);

    @Test
    void parsesValidFormat() {
        assertEquals(YearMonth.of(2028, 12), CardExpiry.parse("12/28").orElseThrow());
        assertEquals(YearMonth.of(2027, 1), CardExpiry.parse(" 01/27 ").orElseThrow());
    }

    @Test
    void rejectsInvalidFormat() {
        for (String value : new String[]{null, "", "1/28", "13/28", "00/28", "12/2028", "12-28", "ab/cd", "12/28/1"}) {
            assertTrue(CardExpiry.parse(value).isEmpty(), "should be rejected: " + value);
        }
    }

    @Test
    void currentMonthIsStillValid() {
        assertTrue(CardExpiry.isUsable(YearMonth.of(2026, 11), NOW));
    }

    @Test
    void previousMonthIsExpired() {
        assertFalse(CardExpiry.isUsable(YearMonth.of(2026, 10), NOW));
    }

    @Test
    void decemberBoundary() {
        assertTrue(CardExpiry.isUsable(YearMonth.of(2026, 12), YearMonth.of(2026, 12)));
        assertFalse(CardExpiry.isUsable(YearMonth.of(2026, 12), YearMonth.of(2027, 1)));
    }

    @Test
    void tooFarInFutureIsRejected() {
        assertTrue(CardExpiry.isUsable(YearMonth.of(2036, 11), NOW));
        assertFalse(CardExpiry.isUsable(YearMonth.of(2036, 12), NOW));
    }
}