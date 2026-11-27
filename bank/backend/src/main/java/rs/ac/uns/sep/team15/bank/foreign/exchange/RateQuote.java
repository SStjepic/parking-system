package rs.ac.uns.sep.team15.bank.foreign.exchange;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RateQuote(
        String currencyCode,
        BigDecimal buyRate,
        BigDecimal middleRate,
        BigDecimal sellRate,
        LocalDate validForDate) {
}
