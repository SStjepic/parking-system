package rs.ac.uns.sep.team15.parkingsystem.support;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Builds and signs webhooks like the PSP, independently of the verifier under test. */
public final class TestWebhooks {

    public static final String SECRET = "psp_whsec_test-secret";

    private TestWebhooks() {
    }

    public static String sign(String secret, String timestamp, String path, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((timestamp + "\nPOST\n" + path + "\n").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A contract body; {@code globalTransactionId} only for {@code SUCCESS}, like a card payment. */
    public static Event event(UUID merchantOrderId, String status, String amount, String occurredAt) {
        return new Event(UUID.randomUUID().toString(), merchantOrderId.toString(), "psp-" + merchantOrderId, status,
                amount, "RSD", occurredAt);
    }

    public record Event(
            String eventId,
            String merchantOrderId,
            String pspTransactionId,
            String status,
            String amount,
            String currency,
            String occurredAt
    ) {

        public Event withPspTransactionId(String id) {
            return new Event(eventId, merchantOrderId, id, status, amount, currency, occurredAt);
        }

        public Event withAmount(String amount, String currency) {
            return new Event(eventId, merchantOrderId, pspTransactionId, status, amount, currency, occurredAt);
        }

        public Event withNewEventId() {
            return new Event(UUID.randomUUID().toString(), merchantOrderId, pspTransactionId, status, amount, currency,
                    occurredAt);
        }

        public String json() {
            boolean success = status.equals("SUCCESS");
            return ("{\"eventId\":\"%s\",\"type\":\"PAYMENT\",\"merchantOrderId\":\"%s\",\"pspTransactionId\":\"%s\","
                    + "\"status\":\"%s\",\"amount\":\"%s\",\"currency\":\"%s\",\"occurredAt\":\"%s\","
                    + "\"paymentMethod\":\"CARD\",\"globalTransactionId\":%s}")
                    .formatted(eventId, merchantOrderId, pspTransactionId, status, amount, currency, occurredAt,
                            success ? "\"GTX-" + eventId.substring(0, 8) + "\"" : "null");
        }
    }
}
