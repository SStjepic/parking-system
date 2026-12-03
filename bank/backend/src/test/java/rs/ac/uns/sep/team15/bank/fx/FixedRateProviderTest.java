package rs.ac.uns.sep.team15.bank.fx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.foreign.exchange.provider.FixedRateProvider;
import rs.ac.uns.sep.team15.bank.foreign.exchange.config.FxProperties;
import rs.ac.uns.sep.team15.bank.foreign.exchange.provider.RateQuote;

class FixedRateProviderTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-11-25T10:00:00Z"), ZoneOffset.UTC);

    private FxProperties props(Map<String, BigDecimal> rates) {
        return new FxProperties("fixed", List.of("RSD", "EUR"), Duration.ofHours(24),
                new BigDecimal("20"), new BigDecimal("2"), rates);
    }

    @Test
    void returnsConfiguredRatesAsMiddleRates() {
        FixedRateProvider provider = new FixedRateProvider(props(Map.of("eur", new BigDecimal("117.2"))), clock);
        List<RateQuote> quotes = provider.fetchRates();
        assertEquals(1, quotes.size());
        assertEquals("EUR", quotes.get(0).currencyCode());
        assertEquals(0, new BigDecimal("117.2").compareTo(quotes.get(0).middleRate()));
        assertEquals(LocalDate.of(2026, 11, 25), quotes.get(0).validForDate());
    }

    @Test
    void missingConfigurationGivesNoRates() {
        assertTrue(new FixedRateProvider(props(null), clock).fetchRates().isEmpty());
    }
}