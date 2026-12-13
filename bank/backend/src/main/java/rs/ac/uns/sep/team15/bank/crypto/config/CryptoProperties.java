package rs.ac.uns.sep.team15.bank.crypto.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.crypto")
public record CryptoProperties(
        String panEncryptionKey,
        String merchantKeyEncryptionKey,
        String totpEncryptionKey,
        String panHashKey,
        String cvvKey,
        String customerPiiEncryptionKey,
        String customerPiiHashKey,
        String customerTotpEncryptionKey) {
}
