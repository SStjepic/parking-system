package rs.ac.uns.sep.team15.bank.fx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import rs.ac.uns.sep.team15.bank.foreign.exchange.provider.NbsExchangeRateProvider;
import rs.ac.uns.sep.team15.bank.foreign.exchange.provider.RateQuote;

public class NbsExchangeRateProviderTest {
    private static final String URL = "http://test.local/api/v1/rates/today";

    private static final String BODY = """
            {"rates":[
              {"code":"EUR","date":"2026-11-25","date_from":"2026-11-24","number":253,"parity":1,
               "cash_buy":122.608,"cash_sell":124.3366,
               "exchange_buy":123.1019,"exchange_middle":123.4723,"exchange_sell":123.8427},
              {"code":"jpy","date":"2026-11-25","date_from":"2026-11-25","number":253,"parity":100,
               "cash_buy":60.0,"cash_sell":62.0,
               "exchange_buy":70.0,"exchange_middle":71.0,"exchange_sell":72.0}
            ]}""";

    private MockRestServiceServer server;
    private NbsExchangeRateProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://test.local/api/v1");
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new NbsExchangeRateProvider(builder.build());
    }

    private void respondWith(String body) {
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    private static boolean same(String expected, BigDecimal actual) {
        return new BigDecimal(expected).compareTo(actual) == 0;
    }

    @Test
    void mapsExchangeRatesAndIgnoresUnknownFields() {
        respondWith(BODY);
        List<RateQuote> quotes = provider.fetchRates();

        assertEquals(2, quotes.size());
        RateQuote eur = quotes.get(0);
        assertEquals("EUR", eur.currencyCode());
        assertTrue(same("123.1019", eur.buyRate()));
        assertTrue(same("123.4723", eur.middleRate()));
        assertTrue(same("123.8427", eur.sellRate()));
        assertEquals(LocalDate.of(2026, 11, 25), eur.validForDate());
        server.verify();
    }

    @Test
    void dividesByParityAndUppercasesTheCode() {
        respondWith(BODY);
        RateQuote jpy = provider.fetchRates().get(1);
        assertEquals("JPY", jpy.currencyCode());
        assertTrue(same("0.72", jpy.sellRate()));
        assertTrue(same("0.71", jpy.middleRate()));
    }

    @Test
    void emptyListGivesNoQuotes() {
        respondWith("{\"rates\":[]}");
        assertTrue(provider.fetchRates().isEmpty());
    }

    @Test
    void entriesWithBadDataAreSkipped() {
        String body = """
                {"rates":[
                  {"code":"EUR","date":"2026-11-25","parity":0,"exchange_sell":1.0},
                  {"code":"USD","date":"not-a-date","parity":1,"exchange_sell":1.0},
                  {"date":"2026-11-25","parity":1,"exchange_sell":1.0},
                  {"code":"CHF","date":"2026-11-25","parity":1,"exchange_sell":124.0}
                ]}""";
        respondWith(body);
        List<RateQuote> quotes = provider.fetchRates();
        assertEquals(1, quotes.size());
        assertEquals("CHF", quotes.get(0).currencyCode());
        assertNull(quotes.get(0).middleRate());
    }

    @Test
    void serverErrorIsReportedAsException() {
        server.expect(requestTo(URL)).andRespond(withServerError());
        assertThrows(RuntimeException.class, () -> provider.fetchRates());
    }
}
