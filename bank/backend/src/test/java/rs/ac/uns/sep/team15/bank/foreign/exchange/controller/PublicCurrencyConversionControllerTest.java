package rs.ac.uns.sep.team15.bank.foreign.exchange.controller;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import rs.ac.uns.sep.team15.bank.foreign.exchange.model.ExchangeRate;
import rs.ac.uns.sep.team15.bank.foreign.exchange.repository.ExchangeRateRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PublicCurrencyConversionControllerTest {

    private static final String PATH = "/api/public/exchange/convert";

    @Autowired MockMvc mvc;
    @Autowired ExchangeRateRepository rates;
    @Autowired Clock clock;

    @BeforeEach
    void setUp() {
        rates.deleteAll();
        ExchangeRate eur = new ExchangeRate();
        eur.setCurrencyCode("EUR");
        eur.setSellRate(new BigDecimal("117.50000000"));
        eur.setSource("test");
        eur.setValidForDate(LocalDate.now(clock));
        eur.setFetchedAt(clock.instant());
        rates.saveAndFlush(eur);
    }

    @Test
    void anonymousCallerCanConvertUsingTheBankSellRate() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":"10.00","currency":"EUR"}
                                """))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.originalAmount").value(10.0))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.rate").value(117.5))
                .andExpect(jsonPath("$.amountRsd").value(1175.0));
    }

    @Test
    void conversionFromRsdDoesNotNeedAnExchangeRate() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":"250.00","currency":"RSD"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("RSD"))
                .andExpect(jsonPath("$.rate").value(1.0))
                .andExpect(jsonPath("$.amountRsd").value(250.0));
    }

    @Test
    void invalidAmountAndUnsupportedCurrencyAreRejected() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":"10.005","currency":"EUR"}
                                """))
                .andExpect(status().isBadRequest());

        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":"0","currency":"EUR"}
                                """))
                .andExpect(status().isBadRequest());

        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":"10.00","currency":"GBP"}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void missingRateReturnsServiceUnavailable() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":"10.00","currency":"CHF"}
                                """))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void malformedBodyIsRejected() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":"nope","currency":"EUR"}
                                """))
                .andExpect(status().isBadRequest());
    }
}