package rs.ac.uns.sep.team15.bank.auth.mfa;

import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Locale;
import java.util.OptionalLong;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;


@Component
public class TotpService {

    public static final int DIGITS = 6;
    public static final long PERIOD_SECONDS = 30;

    private static final int SECRET_BYTES = 20;
    private static final int WINDOW_STEPS = 1;
    private static final int MODULUS = 1_000_000;
    private static final String CODE_PATTERN = "\\d{" + DIGITS + "}";

    private final Clock clock;
    private final String issuer;
    private final SecureRandom random = new SecureRandom();

    public TotpService(Clock clock, @Value("${app.mfa.issuer:SEP Bank}") String issuer) {
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalStateException("app.mfa.issuer must not be blank");
        }
        this.clock = clock;
        this.issuer = issuer.trim();
    }

    public String newSecret() {
        byte[] bytes = new byte[SECRET_BYTES];
        random.nextBytes(bytes);
        return Base32.encode(bytes);
    }

    public long currentStep() {
        return Math.floorDiv(clock.instant().getEpochSecond(), PERIOD_SECONDS);
    }


    public OptionalLong matchingStep(String base32Secret, String code) {
        if (code == null || !code.matches(CODE_PATTERN)) {
            return OptionalLong.empty();
        }
        byte[] key = Base32.decode(base32Secret);
        byte[] entered = code.getBytes(StandardCharsets.US_ASCII);
        long current = currentStep();
        boolean found = false;
        long matched = 0;
        for (long step = current - WINDOW_STEPS; step <= current + WINDOW_STEPS; step++) {
            byte[] expected = hotp(key, step).getBytes(StandardCharsets.US_ASCII);
            if (MessageDigest.isEqual(expected, entered)) {
                found = true;
                matched = step;
            }
        }
        return found ? OptionalLong.of(matched) : OptionalLong.empty();
    }

    public String codeAt(String base32Secret, long step) {
        return hotp(Base32.decode(base32Secret), step);
    }

    public String otpauthUri(String account, String base32Secret) {
        return "otpauth://totp/" + encode(issuer) + ":" + encode(account)
                + "?secret=" + base32Secret
                + "&issuer=" + encode(issuer)
                + "&algorithm=SHA1&digits=" + DIGITS + "&period=" + PERIOD_SECONDS;
    }

    private static String hotp(byte[] key, long counter) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ((hash[offset] & 0x7f) << 24)
                    | ((hash[offset + 1] & 0xff) << 16)
                    | ((hash[offset + 2] & 0xff) << 8)
                    | (hash[offset + 3] & 0xff);
            return String.format(Locale.ROOT, "%0" + DIGITS + "d", binary % MODULUS);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("TOTP computation failed", e);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}