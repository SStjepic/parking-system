package rs.ac.uns.sep.team15.bank.issuing.generator;

import java.time.Clock;
import java.time.YearMonth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import rs.ac.uns.sep.team15.bank.card.validation.CardExpiry;

@Component
public class CardExpiryGenerator {

    private final Clock clock;
    private final int validityYears;

    public CardExpiryGenerator(Clock clock, @Value("${app.card.validity-years}") int validityYears) {
        if (validityYears < 1 || validityYears > CardExpiry.MAX_YEARS_AHEAD) {
            throw new IllegalStateException(
                    "app.card.validity-years must be between 1 and " + CardExpiry.MAX_YEARS_AHEAD);
        }
        this.clock = clock;
        this.validityYears = validityYears;
    }

    /** The card is valid until the end of the returned month. */
    public YearMonth generate() {
        return YearMonth.now(clock).plusYears(validityYears);
    }
}