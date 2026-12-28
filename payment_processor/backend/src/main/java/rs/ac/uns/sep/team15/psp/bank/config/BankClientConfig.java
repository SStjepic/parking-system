package rs.ac.uns.sep.team15.psp.bank.config;

import java.net.http.HttpClient;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(BankProperties.class)
public class BankClientConfig {

    @Bean
    RestClient bankRestClient(BankProperties props) {
        requireText("psp.bank.base-url", props.baseUrl());
        requireText("psp.bank.merchant-id", props.merchantId());
        requireText("psp.bank.hmac-key", props.hmacKey());
        props.hmacKeyBytes();
        requireText("psp.bank.allowed-redirect-origin", props.allowedRedirectOrigin());
        // PCI DSS req. 4: HMAC authenticates a message but does not encrypt it, so TLS is mandatory.
        if (!props.allowInsecureHttp() && !props.baseUrl().startsWith("https://")) {
            throw new IllegalStateException("psp.bank.base-url must use https");
        }

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(props.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)   // a redirect from the bank is a failure
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(props.readTimeout());

        return RestClient.builder().requestFactory(factory).build();
    }

    private static void requireText(String name, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing configuration: " + name);
        }
    }
}