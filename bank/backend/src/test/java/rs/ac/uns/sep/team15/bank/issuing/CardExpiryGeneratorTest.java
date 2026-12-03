package rs.ac.uns.sep.team15.bank.issuing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.bank.card.validation.CardExpiry;
import rs.ac.uns.sep.team15.bank.issuing.generator.CardExpiryGenerator;

class CardExpiryGeneratorTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-11-25T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void addsConfiguredNumberOfYears() {
        assertEquals(YearMonth.of(2029, 11), new CardExpiryGenerator(clock, 3).generate());
        assertEquals(YearMonth.of(2027, 11), new CardExpiryGenerator(clock, 1).generate());
    }

    @Test
    void generatedExpiryIsAcceptedByTheValidator() {
        YearMonth now = YearMonth.of(2026, 11);
        assertTrue(CardExpiry.isUsable(new CardExpiryGenerator(clock, 3).generate(), now));
        assertTrue(CardExpiry.isUsable(
                new CardExpiryGenerator(clock, CardExpiry.MAX_YEARS_AHEAD).generate(), now));
    }

    @Test
    void invalidValidityFailsAtStartup() {
        assertThrows(IllegalStateException.class, () -> new CardExpiryGenerator(clock, 0));
        assertThrows(IllegalStateException.class,
                () -> new CardExpiryGenerator(clock, CardExpiry.MAX_YEARS_AHEAD + 1));
    }
}