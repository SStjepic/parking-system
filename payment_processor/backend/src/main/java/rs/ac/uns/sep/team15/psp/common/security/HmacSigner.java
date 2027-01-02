package rs.ac.uns.sep.team15.psp.common.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/**
 * HMAC-SHA256 signing for timestamped PSP integration requests and callbacks.
 * Signed string: timestamp + "\n" + METHOD + "\n" + raw path and query + "\n" + exact body bytes.
 */
@Component
public class HmacSigner {

    private static final String ALGORITHM = "HmacSHA256";

    public String sign(String key, String timestamp, String method, String rawPathAndQuery, byte[] body) {
        return sign(key.getBytes(StandardCharsets.UTF_8), timestamp, method, rawPathAndQuery, body);
    }

    public String sign(byte[] key, String timestamp, String method, String rawPathAndQuery, byte[] body) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            mac.update((timestamp + "\n" + method + "\n" + rawPathAndQuery + "\n")
                    .getBytes(StandardCharsets.UTF_8));
            mac.update(body);
            return HexFormat.of().formatHex(mac.doFinal());   // lowercase hex
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC computation failed", e);
        }
    }

    /** Constant-time comparison, so response timing reveals nothing about the signature. */
    public boolean matches(String expectedHex, String providedHex) {
        return MessageDigest.isEqual(
                expectedHex.getBytes(StandardCharsets.UTF_8),
                providedHex.getBytes(StandardCharsets.UTF_8));
    }
}