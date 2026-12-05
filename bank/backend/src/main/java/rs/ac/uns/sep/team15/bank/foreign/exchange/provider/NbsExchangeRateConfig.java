package rs.ac.uns.sep.team15.bank.foreign.exchange.provider;

import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class NbsExchangeRateConfig {

    @Bean
    @ConditionalOnProperty(prefix = "app.fx", name = "provider", havingValue = "nbs")
    ExchangeRateProvider nbsExchangeRateProvider(
            @Value("${app.fx.nbs.base-url}") String baseUrl,
            @Value("${app.fx.http-timeout-ms}") int timeoutMs) {
        Duration timeout = Duration.ofMillis(timeoutMs);
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(timeout).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(timeout);

        RestClient restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader("Accept", "application/json")
                .build();
        return new NbsExchangeRateProvider(restClient);
    }
}