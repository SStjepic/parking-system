package rs.ac.uns.sep.team15.psp.bank.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "psp.bank")
public record BankProperties(
        String baseUrl,
        String merchantId,
        String hmacKey,
        String allowedRedirectOrigin,
        @DefaultValue("false") boolean allowInsecureHttp,
        @DefaultValue("PT2S") Duration connectTimeout,
        @DefaultValue("PT5S") Duration readTimeout,
        @DefaultValue("PT5M") Duration callbackTolerance) {}