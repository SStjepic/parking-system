package rs.ac.uns.sep.team15.bank.auth.signature;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * HMAC-SHA256 over: timestamp, "\n", HTTP method, "\n", path with query string, "\n", request body.
 * The result is lowercase hex.
 */
public final class PspSignature {

    private static final String ALGORITHM = "HmacSHA256";

    private PspSignature() {
    }

    public static String sign(byte[] key, String timestamp, String method, String target, byte[] body) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            mac.update((timestamp + "\n" + method + "\n" + target + "\n").getBytes(StandardCharsets.UTF_8));
            mac.update(body);
            return HexFormat.of().formatHex(mac.doFinal());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Signature calculation failed", e);
        }
    }

    public static boolean verify(byte[] key, String timestamp, String method, String target, byte[] body,
                                 String providedSignature) {
        if (providedSignature == null) {
            return false;
        }
        byte[] expected = sign(key, timestamp, method, target, body).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = providedSignature.getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }
}