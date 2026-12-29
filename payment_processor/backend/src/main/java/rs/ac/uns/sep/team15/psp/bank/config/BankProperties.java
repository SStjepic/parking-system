package rs.ac.uns.sep.team15.psp.bank.config;

import java.time.Duration;
import java.util.Base64;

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
        @DefaultValue("PT5M") Duration callbackTolerance) {

    public byte[] hmacKeyBytes() {
        byte[] key;
        try {
            key = Base64.getDecoder().decode(hmacKey);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("psp.bank.hmac-key must be Base64 encoded", e);
        }
        if (key.length != 32) {
            throw new IllegalStateException("psp.bank.hmac-key must decode to 32 bytes");
        }
        return key;
    }
}