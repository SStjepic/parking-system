package rs.ac.uns.sep.team15.bank.fx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.ServiceUnavailableException;
import rs.ac.uns.sep.team15.bank.foreign.exchange.config.FxProperties;
import rs.ac.uns.sep.team15.bank.foreign.exchange.model.ExchangeRate;
import rs.ac.uns.sep.team15.bank.foreign.exchange.repository.ExchangeRateRepository;
import rs.ac.uns.sep.team15.bank.foreign.exchange.service.Conversion;
import rs.ac.uns.sep.team15.bank.foreign.exchange.service.CurrencyConversionService;

@SpringBootTest
@ActiveProfiles("test")
class CurrencyConversionServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");

    @Autowired
    ExchangeRateRepository repository;

    private CurrencyConversionService service;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        FxProperties properties = new FxProperties("none", List.of("RSD", "EUR", "USD", "CHF"),
                Duration.ofHours(24), new BigDecimal("20"), new BigDecimal("2"), Map.of());
        service = new CurrencyConversionService(repository, properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void saveRate(String code, String middle, String sell, Instant fetchedAt) {
        ExchangeRate rate = new ExchangeRate();
        rate.setCurrencyCode(code);
        rate.setMiddleRate(middle == null ? null : new BigDecimal(middle));
        rate.setSellRate(sell == null ? null : new BigDecimal(sell));
        rate.setSource("test");
        rate.setValidForDate(LocalDate.of(2026, 11, 25));
        rate.setFetchedAt(fetchedAt);
        repository.saveAndFlush(rate);
    }

    @Test
    void rsdIsNotConverted() {
        Conversion result = service.convertToRsd(new BigDecimal("250.00"), "RSD");
        assertEquals(0, new BigDecimal("250.00").compareTo(result.amountRsd()));
        assertEquals(0, BigDecimal.ONE.compareTo(result.rate()));
    }

    @Test
    void usesSellRateWhenAvailable() {
        saveRate("EUR", "117.0000", "117.5000", NOW);
        Conversion result = service.convertToRsd(new BigDecimal("10.00"), "EUR");
        assertEquals(0, new BigDecimal("1175.00").compareTo(result.amountRsd()));
        assertEquals(0, new BigDecimal("117.5").compareTo(result.rate()));
    }

    @Test
    void usesMiddleRateWithMarginWhenSellIsMissing() {
        saveRate("EUR", "117.0000", null, NOW);
        Conversion result = service.convertToRsd(new BigDecimal("10.00"), "EUR");
        assertEquals(0, new BigDecimal("119.34").compareTo(result.rate()));
        assertEquals(0, new BigDecimal("1193.40").compareTo(result.amountRsd()));
    }

    @Test
    void roundsHalfUpToTwoDecimals() {
        saveRate("USD", null, "100.5000", NOW);
        Conversion result = service.convertToRsd(new BigDecimal("0.05"), "USD");
        assertEquals(0, new BigDecimal("5.03").compareTo(result.amountRsd()));
    }

    @Test
    void keepsTheFractionOfTheRate() {
        saveRate("EUR", null, "117.4567", NOW);
        Conversion result = service.convertToRsd(new BigDecimal("3.33"), "EUR");
        assertEquals(0, new BigDecimal("391.13").compareTo(result.amountRsd()));
    }

    @Test
    void usesTheLatestRate() {
        saveRate("EUR", null, "100.0000", NOW.minusSeconds(3600));
        saveRate("EUR", null, "110.0000", NOW.minusSeconds(60));
        Conversion result = service.convertToRsd(new BigDecimal("1.00"), "EUR");
        assertEquals(0, new BigDecimal("110.00").compareTo(result.amountRsd()));
    }

    @Test
    void currencyCodeIsCaseInsensitive() {
        saveRate("EUR", null, "117.5000", NOW);
        Conversion result = service.convertToRsd(new BigDecimal("1.00"), " eur ");
        assertEquals("EUR", result.currency());
    }

    @Test
    void staleRateIsUnavailable() {
        saveRate("EUR", null, "117.5000", NOW.minus(Duration.ofHours(25)));
        assertThrows(ServiceUnavailableException.class,
                () -> service.convertToRsd(new BigDecimal("10.00"), "EUR"));
    }

    @Test
    void rateExactlyAtTheAgeLimitIsStillAccepted() {
        saveRate("EUR", null, "117.5000", NOW.minus(Duration.ofHours(24)));
        assertEquals(0, new BigDecimal("1175.00")
                .compareTo(service.convertToRsd(new BigDecimal("10.00"), "EUR").amountRsd()));
    }

    @Test
    void missingRateIsUnavailable() {
        assertThrows(ServiceUnavailableException.class,
                () -> service.convertToRsd(new BigDecimal("10.00"), "CHF"));
    }

    @Test
    void rateWithoutSellAndMiddleIsUnavailable() {
        saveRate("USD", null, null, NOW);
        assertThrows(ServiceUnavailableException.class,
                () -> service.convertToRsd(new BigDecimal("10.00"), "USD"));
    }

    @Test
    void unsupportedCurrenciesAreRejected() {
        assertThrows(BadRequestException.class, () -> service.convertToRsd(new BigDecimal("1.00"), "GBP"));
        assertThrows(BadRequestException.class, () -> service.convertToRsd(new BigDecimal("1.00"), "XXX1"));
        assertThrows(BadRequestException.class, () -> service.convertToRsd(new BigDecimal("1.00"), ""));
        assertThrows(BadRequestException.class, () -> service.convertToRsd(new BigDecimal("1.00"), null));
    }

    @Test
    void tooManyDecimalPlacesAreRejected() {
        saveRate("EUR", null, "117.5000", NOW);
        assertThrows(BadRequestException.class, () -> service.convertToRsd(new BigDecimal("10.005"), "EUR"));
        assertEquals(0, new BigDecimal("1175.00")
                .compareTo(service.convertToRsd(new BigDecimal("10.000"), "EUR").amountRsd()));
    }

    @Test
    void nonPositiveAmountsAreRejected() {
        assertThrows(BadRequestException.class, () -> service.convertToRsd(BigDecimal.ZERO, "RSD"));
        assertThrows(BadRequestException.class, () -> service.convertToRsd(new BigDecimal("-1.00"), "RSD"));
        assertThrows(BadRequestException.class, () -> service.convertToRsd(null, "RSD"));
    }
}