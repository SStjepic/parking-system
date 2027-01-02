package rs.ac.uns.sep.team15.psp.paypal.config;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class PayPalClientConfig {

    private static final Set<String> PAYPAL_API_HOSTS =
            Set.of("api-m.paypal.com", "api-m.sandbox.paypal.com");

    @Bean("paypalRestClient")
    RestClient paypalRestClient(
            @Value("${psp.paypal.base-url}") String baseUrl,
            @Value("${psp.paypal.connect-timeout}") Duration connectTimeout,
            @Value("${psp.paypal.read-timeout}") Duration readTimeout) {
        URI uri = URI.create(baseUrl);
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || !PAYPAL_API_HOSTS.contains(uri.getHost())
                || uri.getRawQuery() != null || uri.getRawFragment() != null
                || (uri.getRawPath() != null && !uri.getRawPath().isEmpty()
                && !"/".equals(uri.getRawPath()))) {
            throw new IllegalStateException("psp.paypal.base-url must be an official PayPal API origin");
        }

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(readTimeout);
        return RestClient.builder()
                .baseUrl(uri.getScheme() + "://" + uri.getAuthority())
                .requestFactory(factory)
                .build();
    }
}
