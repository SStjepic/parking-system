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
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import rs.ac.uns.sep.team15.bank.foreign.exchange.config.FxProperties;
import rs.ac.uns.sep.team15.bank.foreign.exchange.model.ExchangeRate;
import rs.ac.uns.sep.team15.bank.foreign.exchange.provider.ExchangeRateProvider;
import rs.ac.uns.sep.team15.bank.foreign.exchange.provider.RateQuote;
import rs.ac.uns.sep.team15.bank.foreign.exchange.repository.ExchangeRateRepository;
import rs.ac.uns.sep.team15.bank.foreign.exchange.service.ExchangeRateRefreshService;

@SpringBootTest
@ActiveProfiles("test")
class ExchangeRateRefreshServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-25T10:00:00Z"), ZoneOffset.UTC);

    @Autowired
    ExchangeRateRepository repository;

    private final AtomicReference<List<RateQuote>> quotes = new AtomicReference<>(List.of());
    private boolean failing;
    private ExchangeRateRefreshService service;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        failing = false;
        ExchangeRateProvider provider = new ExchangeRateProvider() {
            @Override
            public String name() {
                return "test-provider";
            }

            @Override
            public List<RateQuote> fetchRates() {
                if (failing) {
                    throw new IllegalStateException("source down");
                }
                return quotes.get();
            }
        };
        FxProperties properties = new FxProperties("none", List.of("RSD", "EUR", "USD"),
                Duration.ofHours(24), new BigDecimal("20"), new BigDecimal("2"), Map.of());
        service = new ExchangeRateRefreshService(repository, properties, Optional.of(provider), CLOCK);
    }

    private static RateQuote quote(String code, String middle, String sell) {
        return new RateQuote(code, null, middle == null ? null : new BigDecimal(middle),
                sell == null ? null : new BigDecimal(sell), LocalDate.of(2026, 11, 25));
    }

    @Test
    void savesValidQuotes() {
        quotes.set(List.of(quote("EUR", "117.0", "117.5"), quote("USD", "108.0", null)));
        assertEquals(2, service.refresh());
        ExchangeRate eur = repository.findFirstByCurrencyCodeOrderByFetchedAtDesc("EUR").orElseThrow();
        assertEquals("test-provider", eur.getSource());
        assertEquals(0, new BigDecimal("117.5").compareTo(eur.getSellRate()));
    }

    @Test
    void skipsCurrenciesThatAreNotAllowedAndRsd() {
        quotes.set(List.of(quote("GBP", "135.0", null), quote("RSD", "1", null), quote("EUR", "117.0", null)));
        assertEquals(1, service.refresh());
        assertTrue(repository.findFirstByCurrencyCodeOrderByFetchedAtDesc("GBP").isEmpty());
        assertTrue(repository.findFirstByCurrencyCodeOrderByFetchedAtDesc("RSD").isEmpty());
    }

    @Test
    void rejectsNonPositiveAndEmptyQuotes() {
        quotes.set(List.of(quote("EUR", "0", null), quote("USD", null, null)));
        assertEquals(0, service.refresh());
    }

    @Test
    void rejectsSuddenJump() {
        quotes.set(List.of(quote("EUR", "100.0", null)));
        assertEquals(1, service.refresh());
        quotes.set(List.of(quote("EUR", "125.0", null)));
        assertEquals(0, service.refresh());
    }

    @Test
    void acceptsChangeWithinTheLimit() {
        quotes.set(List.of(quote("EUR", "100.0", null)));
        service.refresh();
        quotes.set(List.of(quote("EUR", "115.0", null)));
        assertEquals(1, service.refresh());
    }

    @Test
    void providerFailureDoesNotThrowAndKeepsOldRates() {
        quotes.set(List.of(quote("EUR", "117.0", null)));
        service.refresh();
        failing = true;
        assertEquals(0, service.refresh());
        assertTrue(repository.findFirstByCurrencyCodeOrderByFetchedAtDesc("EUR").isPresent());
    }

    @Test
    void missingProviderDoesNothing() {
        FxProperties properties = new FxProperties("none", List.of("EUR"),
                Duration.ofHours(24), new BigDecimal("20"), new BigDecimal("2"), Map.of());
        ExchangeRateRefreshService noProvider =
                new ExchangeRateRefreshService(repository, properties, Optional.empty(), CLOCK);
        assertEquals(0, noProvider.refresh());
    }
}