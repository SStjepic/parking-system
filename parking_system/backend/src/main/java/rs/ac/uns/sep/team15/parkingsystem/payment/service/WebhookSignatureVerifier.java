package rs.ac.uns.sep.team15.parkingsystem.payment.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.UnauthorizedException;

/** Webhook authentication (contract: docs/api/psp-parking.md, ADR 0016). Never logs the secret or the signature. */
@Slf4j
@Component
public class WebhookSignatureVerifier {

    static final long TOLERANCE_SECONDS = 300;
    private static final Pattern TIMESTAMP = Pattern.compile("[0-9]{1,12}");
    private static final String ALGORITHM = "HmacSHA256";

    private final byte[] secret;
    private final Clock clock;

    public WebhookSignatureVerifier(@Value("${psp.webhook-signing-secret:}") String secret, Clock clock) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.clock = clock;
    }

    /** Checks in the contract's order; any failure is a 401. {@code pathAndQuery} is the raw request target. */
    public void verify(String eventId, String timestamp, String signature, String pathAndQuery, byte[] body) {
        if (secret.length == 0) {
            log.error("PSP_WEBHOOK_SECRET is not set, rejecting webhook event {}", eventId);
            throw new UnauthorizedException();
        }
        if (eventId == null || timestamp == null || signature == null) {
            throw reject(eventId, "missing header");
        }
        if (!TIMESTAMP.matcher(timestamp).matches()) {
            throw reject(eventId, "malformed timestamp");
        }
        long skew = Instant.now(clock).getEpochSecond() - Long.parseLong(timestamp);
        if (Math.abs(skew) > TOLERANCE_SECONDS) {
            throw reject(eventId, "timestamp outside tolerance");
        }
        byte[] expected = HexFormat.of().formatHex(sign(timestamp, pathAndQuery, body)).getBytes(StandardCharsets.US_ASCII);
        if (!MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.US_ASCII))) {
            throw reject(eventId, "invalid signature");
        }
    }

    private byte[] sign(String timestamp, String pathAndQuery, byte[] body) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM); // per call: Mac isn't thread-safe
            mac.init(new SecretKeySpec(secret, ALGORITHM));
            mac.update((timestamp + "\nPOST\n" + pathAndQuery + "\n").getBytes(StandardCharsets.UTF_8));
            return mac.doFinal(body);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    private static UnauthorizedException reject(String eventId, String reason) {
        log.warn("Webhook rejected: {} (event {})", reason, eventId);
        return new UnauthorizedException();
    }
}
