package rs.ac.uns.sep.team15.psp.integration;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

import org.springframework.stereotype.Component;

@Component
public class CredentialGenerator {

    public static final String API_KEY_PREFIX = "psp_sk_";
    public static final String WEBHOOK_SECRET_PREFIX = "psp_whsec_";

    private static final int RANDOM_BYTES = 32;
    private static final int HINT_VISIBLE_CHARS = 4;

    private final SecureRandom random = new SecureRandom();

    public String generateApiKey() {
        return API_KEY_PREFIX + randomToken();
    }

    public String generateWebhookSecret() {
        return WEBHOOK_SECRET_PREFIX + randomToken();
    }

    /** Mala hex slova, nad cijelim stringom (UTF-8), kako traži ugovor. */
    public String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    /** example: "psp_sk_••••••••Zm4k". */
    public String hint(String value, String prefix) {
        return prefix + "\u2022".repeat(8) + value.substring(value.length() - HINT_VISIBLE_CHARS);
    }

    private String randomToken() {
        byte[] bytes = new byte[RANDOM_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}