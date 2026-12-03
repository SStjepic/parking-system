package rs.ac.uns.sep.team15.bank.foreign.exchange.provider;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

public class NbsExchangeRateProvider implements ExchangeRateProvider {
    private static final int RATE_SCALE = 8;

    private final RestClient restClient;

    public NbsExchangeRateProvider(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public String name() {
        return "kurs.resenje.org (NBS)";
    }

    @Override
    public List<RateQuote> fetchRates() {
        NbsRatesResponse response = restClient.get()
                .uri("/rates/today")
                .retrieve()
                .body(NbsRatesResponse.class);
        if (response == null || response.rates() == null) {
            return List.of();
        }
        List<RateQuote> quotes = new ArrayList<>();
        for (NbsRate rate : response.rates()) {
            RateQuote quote = toQuote(rate);
            if (quote != null) {
                quotes.add(quote);
            }
        }
        return quotes;
    }

    static RateQuote toQuote(NbsRate  rate) {
        if (rate == null || rate.code() == null || rate.date() == null || rate.parity() <= 0) {
            return null;
        }
        LocalDate date;
        try {
            date = LocalDate.parse(rate.date());
        } catch (DateTimeParseException e) {
            return null;
        }
        return new RateQuote(
                rate.code().toUpperCase(Locale.ROOT),
                perUnit(rate.exchangeBuy(), rate.parity()),
                perUnit(rate.exchangeMiddle(), rate.parity()),
                perUnit(rate.exchangeSell(), rate.parity()),
                date);
    }

    private static BigDecimal perUnit(BigDecimal value, int parity) {
        return value == null
                ? null
                : value.divide(BigDecimal.valueOf(parity), RATE_SCALE, RoundingMode.HALF_UP);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record NbsRate (
            String code,
            String date,
            int parity,
            @JsonProperty("exchange_buy") BigDecimal exchangeBuy,
            @JsonProperty("exchange_middle") BigDecimal exchangeMiddle,
            @JsonProperty("exchange_sell") BigDecimal exchangeSell) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record NbsRatesResponse (List<NbsRate > rates) {
    }
}
