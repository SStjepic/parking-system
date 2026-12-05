package rs.ac.uns.sep.team15.bank.foreign.exchange.provider;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import rs.ac.uns.sep.team15.bank.foreign.exchange.config.FxProperties;

@Component
@ConditionalOnProperty(prefix = "app.fx", name = "provider", havingValue = "fixed")
public class FixedRateProvider implements ExchangeRateProvider {

    private final FxProperties properties;
    private final Clock clock;

    public FixedRateProvider(FxProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "fixed";
    }

    @Override
    public List<RateQuote> fetchRates() {
        List<RateQuote> quotes = new ArrayList<>();
        Map<String, BigDecimal> rates = properties.fixedRates();
        if (rates == null) {
            return quotes;
        }
        LocalDate today = LocalDate.now(clock);
        rates.forEach((code, rate) ->
                quotes.add(new RateQuote(code.toUpperCase(), null, rate, null, today)));
        return quotes;
    }
}