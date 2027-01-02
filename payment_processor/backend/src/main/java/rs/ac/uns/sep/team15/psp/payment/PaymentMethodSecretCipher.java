package rs.ac.uns.sep.team15.psp.payment;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import rs.ac.uns.sep.team15.psp.common.security.AesGcmCipher;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Component
public class PaymentMethodSecretCipher {

    private final String base64Key;
    private final ObjectMapper objectMapper;
    private volatile AesGcmCipher cipher;

    public PaymentMethodSecretCipher(
            @Value("${psp.crypto.method-config-key:}") String base64Key,
            ObjectMapper objectMapper) {
        this.base64Key = base64Key;
        this.objectMapper = objectMapper;
    }

    public String encrypt(Map<String, String> secrets) {
        if (secrets.isEmpty()) return null;
        try {
            return cipher().encrypt(objectMapper.writeValueAsString(secrets));
        } catch (JacksonException exception) {
            throw new IllegalStateException("Unable to serialize payment method secrets", exception);
        }
    }

    public Map<String, String> decrypt(String encryptedSecrets) {
        if (encryptedSecrets == null) return Map.of();
        try {
            Map<String, String> secrets = objectMapper.readValue(
                    cipher().decrypt(encryptedSecrets), new TypeReference<>() {});
            if (secrets == null) {
                throw new IllegalStateException("Encrypted payment method secrets are empty");
            }
            return Map.copyOf(secrets);
        } catch (JacksonException exception) {
            throw new IllegalStateException("Unable to deserialize payment method secrets", exception);
        }
    }

    private AesGcmCipher cipher() {
        AesGcmCipher current = cipher;
        if (current == null) {
            synchronized (this) {
                current = cipher;
                if (current == null) {
                    if (base64Key == null || base64Key.isBlank()) {
                        throw new IllegalStateException(
                                "PSP_PAYMENT_METHOD_CONFIG_KEY is required for payment method secrets");
                    }
                    current = new AesGcmCipher(
                            base64Key, "PSP_PAYMENT_METHOD_CONFIG_KEY", "payment method secrets");
                    cipher = current;
                }
            }
        }
        return current;
    }
}
