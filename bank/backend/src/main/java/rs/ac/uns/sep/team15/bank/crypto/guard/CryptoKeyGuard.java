package rs.ac.uns.sep.team15.bank.crypto.guard;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;
import rs.ac.uns.sep.team15.bank.crypto.config.CryptoProperties;

@Component
public class CryptoKeyGuard {

    public CryptoKeyGuard(CryptoProperties properties) {
        List<String> keys = List.of(
                String.valueOf(properties.panEncryptionKey()),
                String.valueOf(properties.merchantKeyEncryptionKey()),
                String.valueOf(properties.totpEncryptionKey()),
                String.valueOf(properties.panHashKey()),
                String.valueOf(properties.cvvKey()),
                String.valueOf(properties.customerPiiEncryptionKey()),
                String.valueOf(properties.customerPiiHashKey()),
                String.valueOf(properties.customerTotpEncryptionKey()));
        Set<String> seen = new HashSet<>();
        for (String key : keys) {
            String trimmed = key.trim();
            if (!trimmed.isEmpty() && !"null".equals(trimmed) && !seen.add(trimmed)) {
                throw new IllegalStateException("Crypto keys must be different from each other");
            }
        }
    }
}