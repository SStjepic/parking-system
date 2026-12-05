package rs.ac.uns.sep.team15.bank.foreign.exchange.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.util.Currency;
import java.util.Locale;

import org.springframework.stereotype.Service;

import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.ServiceUnavailableException;
import rs.ac.uns.sep.team15.bank.foreign.exchange.config.FxProperties;
import rs.ac.uns.sep.team15.bank.foreign.exchange.model.ExchangeRate;
import rs.ac.uns.sep.team15.bank.foreign.exchange.repository.ExchangeRateRepository;

@Service
public class CurrencyConversionService {

    public static final String BASE_CURRENCY = "RSD";
    private static final int RATE_SCALE = 8;
    private static final int RSD_SCALE = 2;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final ExchangeRateRepository repository;
    private final FxProperties properties;
    private final Clock clock;

    public CurrencyConversionService(ExchangeRateRepository repository, FxProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    public Conversion convertToRsd(BigDecimal amount, String currencyCode) {
        if (amount == null || amount.signum() <= 0) {
            throw new BadRequestException("Amount must be positive");
        }
        String code = normalizeCurrency(currencyCode);
        Currency currency = parse(code);
        if (amount.stripTrailingZeros().scale() > currency.getDefaultFractionDigits()) {
            throw new BadRequestException("Too many decimal places for currency " + code);
        }

        if (BASE_CURRENCY.equals(code)) {
            return new Conversion(amount, code,
                    BigDecimal.ONE.setScale(RATE_SCALE), amount.setScale(RSD_SCALE, RoundingMode.HALF_UP));
        }

        ExchangeRate row = repository.findFirstByCurrencyCodeOrderByFetchedAtDesc(code)
                .orElseThrow(() -> new ServiceUnavailableException("Exchange rate is not available"));
        if (Duration.between(row.getFetchedAt(), clock.instant()).compareTo(properties.maxRateAge()) > 0) {
            throw new ServiceUnavailableException("Exchange rate is out of date");
        }

        BigDecimal rate = effectiveRate(row);
        BigDecimal amountRsd = amount.multiply(rate).setScale(RSD_SCALE, RoundingMode.HALF_UP);
        if (amountRsd.signum() <= 0) {
            throw new BadRequestException("Amount is too small");
        }
        return new Conversion(amount, code, rate, amountRsd);
    }

    private BigDecimal effectiveRate(ExchangeRate row) {
        if (row.getSellRate() != null) {
            return row.getSellRate().setScale(RATE_SCALE, RoundingMode.HALF_UP);
        }
        if (row.getMiddleRate() != null) {
            BigDecimal factor = BigDecimal.ONE.add(
                    properties.fallbackMarginPercent().divide(HUNDRED, 10, RoundingMode.HALF_UP));
            return row.getMiddleRate().multiply(factor).setScale(RATE_SCALE, RoundingMode.HALF_UP);
        }
        throw new ServiceUnavailableException("Exchange rate is not available");
    }

    private String normalizeCurrency(String currencyCode) {
        if (currencyCode == null || currencyCode.isBlank()) {
            throw new BadRequestException("Currency is required");
        }
        String code = currencyCode.trim().toUpperCase(Locale.ROOT);
        if (!properties.allowedCurrencies().contains(code)) {
            throw new BadRequestException("Unsupported currency");
        }
        return code;
    }

    private Currency parse(String code) {
        try {
            return Currency.getInstance(code);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Unsupported currency");
        }
    }
}
