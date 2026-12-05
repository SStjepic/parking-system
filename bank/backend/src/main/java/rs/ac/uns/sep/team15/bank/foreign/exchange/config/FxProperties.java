package rs.ac.uns.sep.team15.bank.foreign.exchange.config;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.fx")
public record FxProperties(
        String provider,
        List<String> allowedCurrencies,
        Duration maxRateAge,
        BigDecimal maxChangePercent,
        BigDecimal fallbackMarginPercent,
        Map<String, BigDecimal> fixedRates) {
}