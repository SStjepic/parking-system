package rs.ac.uns.sep.team15.bank.issuing.generator;

import java.security.SecureRandom;
import java.util.Base64;

import org.springframework.stereotype.Component;

@Component
public class MerchantCredentialsGenerator {

    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int ID_LENGTH = 12;
    private static final int HMAC_KEY_BYTES = 32;

    private final SecureRandom random = new SecureRandom();

    /** Bank-side merchant identifier, e.g. MRC-7K3QX92LM4PA. */
    public String generateMerchantId() {
        StringBuilder id = new StringBuilder("MRC-");
        for (int i = 0; i < ID_LENGTH; i++) {
            id.append(BASE32_ALPHABET.charAt(random.nextInt(BASE32_ALPHABET.length())));
        }
        return id.toString();
    }

    /** 32 random bytes, Base64-encoded. Shown once to the employee and stored only in encrypted form. */
    public String generateHmacKey() {
        byte[] key = new byte[HMAC_KEY_BYTES];
        random.nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }
}