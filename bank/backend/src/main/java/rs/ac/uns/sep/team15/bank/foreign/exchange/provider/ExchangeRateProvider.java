package rs.ac.uns.sep.team15.bank.foreign.exchange.provider;

import java.util.List;

public interface ExchangeRateProvider {

    String name();

    List<RateQuote> fetchRates();
}