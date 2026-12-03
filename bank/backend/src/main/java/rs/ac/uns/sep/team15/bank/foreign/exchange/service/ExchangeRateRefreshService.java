package rs.ac.uns.sep.team15.bank.foreign.exchange.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import rs.ac.uns.sep.team15.bank.foreign.exchange.config.FxProperties;
import rs.ac.uns.sep.team15.bank.foreign.exchange.model.ExchangeRate;
import rs.ac.uns.sep.team15.bank.foreign.exchange.provider.ExchangeRateProvider;
import rs.ac.uns.sep.team15.bank.foreign.exchange.provider.RateQuote;
import rs.ac.uns.sep.team15.bank.foreign.exchange.repository.ExchangeRateRepository;

@Service
public class ExchangeRateRefreshService {

    private static final Logger log = LoggerFactory.getLogger(ExchangeRateRefreshService.class);
    private static final int RATE_SCALE = 8;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final ExchangeRateRepository repository;
    private final FxProperties properties;
    private final Optional<ExchangeRateProvider> provider;
    private final Clock clock;

    public ExchangeRateRefreshService(ExchangeRateRepository repository, FxProperties properties,
                                      Optional<ExchangeRateProvider> provider, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.provider = provider;
        this.clock = clock;
    }

    public int refresh() {
        if (provider.isEmpty()) {
            log.warn("No exchange rate provider configured; rates are not refreshed");
            return 0;
        }
        List<RateQuote> quotes;
        try {
            quotes = provider.get().fetchRates();
        } catch (RuntimeException e) {
            log.warn("Fetching exchange rates failed: {}", e.getClass().getSimpleName());
            return 0;
        }
        int saved = 0;
        for (RateQuote quote : quotes) {
            if (accept(quote)) {
                repository.save(toEntity(quote));
                saved++;
            }
        }
        log.info("Exchange rates refreshed: {} of {} quotes saved", saved, quotes.size());
        return saved;
    }

    private boolean accept(RateQuote quote) {
        if (quote == null || quote.currencyCode() == null) {
            return false;
        }
        String code = quote.currencyCode().toUpperCase();
        if ("RSD".equals(code) || !properties.allowedCurrencies().contains(code)) {
            return false;
        }
        if (!positiveOrNull(quote.buyRate()) || !positiveOrNull(quote.middleRate())
                || !positiveOrNull(quote.sellRate())) {
            log.warn("Rejected non-positive rate for {}", code);
            return false;
        }
        BigDecimal reference = reference(quote.middleRate(), quote.sellRate(), quote.buyRate());
        if (reference == null) {
            return false;
        }
        Optional<ExchangeRate> previous = repository.findFirstByCurrencyCodeOrderByFetchedAtDesc(code);
        if (previous.isPresent()) {
            ExchangeRate last = previous.get();
            BigDecimal lastReference = reference(last.getMiddleRate(), last.getSellRate(), last.getBuyRate());
            if (lastReference != null && changePercent(lastReference, reference)
                    .compareTo(properties.maxChangePercent()) > 0) {
                log.warn("Rejected rate for {}: change from previous exceeds {}%", code,
                        properties.maxChangePercent());
                return false;
            }
        }
        return true;
    }

    private ExchangeRate toEntity(RateQuote quote) {
        ExchangeRate entity = new ExchangeRate();
        entity.setCurrencyCode(quote.currencyCode().toUpperCase());
        entity.setBuyRate(scale(quote.buyRate()));
        entity.setMiddleRate(scale(quote.middleRate()));
        entity.setSellRate(scale(quote.sellRate()));
        entity.setSource(provider.get().name());
        entity.setValidForDate(quote.validForDate());
        entity.setFetchedAt(clock.instant());
        return entity;
    }

    private static boolean positiveOrNull(BigDecimal value) {
        return value == null || value.signum() > 0;
    }

    private static BigDecimal reference(BigDecimal middle, BigDecimal sell, BigDecimal buy) {
        if (middle != null) {
            return middle;
        }
        return sell != null ? sell : buy;
    }

    private static BigDecimal changePercent(BigDecimal previous, BigDecimal current) {
        return current.subtract(previous).abs().multiply(HUNDRED)
                .divide(previous, 4, RoundingMode.HALF_UP);
    }

    private static BigDecimal scale(BigDecimal value) {
        return value == null ? null : value.setScale(RATE_SCALE, RoundingMode.HALF_UP);
    }
}