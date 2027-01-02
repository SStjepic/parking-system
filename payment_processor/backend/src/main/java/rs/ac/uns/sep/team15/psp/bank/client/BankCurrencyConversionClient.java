package rs.ac.uns.sep.team15.psp.bank.client;

import java.math.BigDecimal;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.bank.config.BankProperties;
import rs.ac.uns.sep.team15.psp.bank.dto.BankCurrencyConversionRequest;
import rs.ac.uns.sep.team15.psp.bank.dto.BankCurrencyConversionResponse;
import rs.ac.uns.sep.team15.psp.bank.exception.BankRejectedException;
import rs.ac.uns.sep.team15.psp.bank.exception.BankUnavailableException;

@Component
@Slf4j
public class BankCurrencyConversionClient {

    private static final String CONVERSION_PATH = "/api/public/exchange/convert";

    private final RestClient restClient;
    private final BankProperties properties;

    public BankCurrencyConversionClient(@Qualifier("bankRestClient") RestClient restClient,
                                        BankProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    public BigDecimal rateToRsd(String currency) {
        BankCurrencyConversionResponse response;
        try {
            response = restClient.post()
                    .uri(UriComponentsBuilder.fromUriString(properties.baseUrl())
                            .path(CONVERSION_PATH)
                            .build()
                            .toUri())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(new BankCurrencyConversionRequest("1.00", currency))
                    .exchange((request, bankResponse) -> {
                        int status = bankResponse.getStatusCode().value();
                        if (status == 200) {
                            return bankResponse.bodyTo(BankCurrencyConversionResponse.class);
                        }
                        log.warn("Bank exchange-rate request for {} returned HTTP {}", currency, status);
                        if (status >= 500 || status == 408 || status == 429) {
                            throw new BankUnavailableException("Bank exchange-rate service answered " + status);
                        }
                        throw new BankRejectedException("Bank rejected exchange-rate request with HTTP " + status);
                    });
        } catch (ResourceAccessException exception) {
            throw new BankUnavailableException("Bank exchange-rate service unreachable", exception);
        } catch (RestClientException exception) {
            throw new BankUnavailableException("Unreadable Bank exchange-rate response", exception);
        }
        if (response == null || response.rate() == null || response.rate().signum() <= 0
                || !currency.equals(response.currency())) {
            throw new BankUnavailableException("Invalid Bank exchange-rate response");
        }
        return response.rate();
    }
}
