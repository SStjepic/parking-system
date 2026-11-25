package rs.ac.uns.sep.team15.bank.crypto;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.crypto")
public record CryptoProperties(String encryptionKey, String panHashKey, String cvvKey) {
}
