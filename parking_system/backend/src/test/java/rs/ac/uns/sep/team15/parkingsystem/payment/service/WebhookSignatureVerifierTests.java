package rs.ac.uns.sep.team15.parkingsystem.payment.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import rs.ac.uns.sep.team15.parkingsystem.common.exception.UnauthorizedException;
import rs.ac.uns.sep.team15.parkingsystem.support.MutableClock;
import rs.ac.uns.sep.team15.parkingsystem.support.TestWebhooks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(OutputCaptureExtension.class)
class WebhookSignatureVerifierTests {

    private static final String SECRET = "psp_whsec_test-secret";
    private static final String PATH = "/api/payments/webhook";
    private static final long TS = 1796472200L;
    private static final byte[] BODY = "{\"eventId\":\"e-1\",\"status\":\"SUCCESS\"}".getBytes(StandardCharsets.UTF_8);

    private final MutableClock clock = new MutableClock(Instant.ofEpochSecond(TS));
    private final WebhookSignatureVerifier verifier = new WebhookSignatureVerifier(SECRET, clock);

    @Test
    void matchesOpensslVector() {
        // { printf '%s\nPOST\n/api/payments/webhook\n' 1796472200; printf '%s' '<BODY>'; } \
        //   | openssl dgst -sha256 -hmac psp_whsec_test-secret -hex
        String expected = "b195b7467e51fff6d88cbbc29673f8be3634810487f5b01dcc0204f9fe08ae57";

        assertThat(TestWebhooks.sign(SECRET, String.valueOf(TS), PATH, BODY)).isEqualTo(expected);
        assertThatCode(() -> verifier.verify("e-1", String.valueOf(TS), expected, PATH, BODY)).doesNotThrowAnyException();
    }

    @Test
    void eachMissingHeaderIsRejected() {
        String sig = sign(TS, PATH, BODY);
        assertRejected(null, String.valueOf(TS), sig, PATH, BODY);
        assertRejected("e-1", null, sig, PATH, BODY);
        assertRejected("e-1", String.valueOf(TS), null, PATH, BODY);
    }

    @Test
    void malformedTimestampIsRejected() {
        for (String ts : new String[]{"", "-1", "1796472200.5", " 1796472200", "abc", "1234567890123"}) {
            assertRejected("e-1", ts, sign(TS, PATH, BODY), PATH, BODY);
        }
    }

    @Test
    void timestampToleranceIsThreeHundredSecondsBothWays() {
        for (long ts : new long[]{TS - 300, TS + 300}) {
            assertThatCode(() -> verifier.verify("e-1", String.valueOf(ts), sign(ts, PATH, BODY), PATH, BODY))
                    .doesNotThrowAnyException();
        }
        for (long ts : new long[]{TS - 301, TS + 301}) {
            assertRejected("e-1", String.valueOf(ts), sign(ts, PATH, BODY), PATH, BODY);
        }
    }

    @Test
    void changedBodyOrPathIsRejected() {
        String sig = sign(TS, PATH, BODY);
        byte[] flipped = BODY.clone();
        flipped[5] ^= 1;

        assertRejected("e-1", String.valueOf(TS), sig, PATH, flipped);
        assertRejected("e-1", String.valueOf(TS), sig, "/api/payments/other", BODY);
        assertRejected("e-1", String.valueOf(TS), sig, PATH + "?x=1", BODY);
    }

    @Test
    void signatureMustBeExactLowercaseHex() {
        String sig = sign(TS, PATH, BODY);

        assertRejected("e-1", String.valueOf(TS), sig.toUpperCase(), PATH, BODY);
        assertRejected("e-1", String.valueOf(TS), sig.substring(1), PATH, BODY);
        assertRejected("e-1", String.valueOf(TS), sig + "0", PATH, BODY);
        assertRejected("e-1", String.valueOf(TS), "", PATH, BODY);
    }

    @Test
    void emptySecretRejectsEverything(CapturedOutput output) {
        WebhookSignatureVerifier unconfigured = new WebhookSignatureVerifier("", clock);
        String signed = sign(TS, PATH, BODY);

        assertThatThrownBy(() -> unconfigured.verify("e-1", String.valueOf(TS), signed, PATH, BODY))
                .isInstanceOf(UnauthorizedException.class);
        assertThat(output).contains("PSP_WEBHOOK_SECRET is not set");
    }

    @Test
    void neverLogsSecretOrSignature(CapturedOutput output) {
        String sig = sign(TS, PATH, BODY);
        String wrong = sig.replace(sig.charAt(0), sig.charAt(0) == 'a' ? 'b' : 'a');

        assertThatThrownBy(() -> verifier.verify("e-1", String.valueOf(TS), wrong, PATH, BODY))
                .isInstanceOf(UnauthorizedException.class)
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain(SECRET, sig, wrong));
        assertThat(output).contains("invalid signature").doesNotContain(SECRET, sig, wrong, "SUCCESS");
    }

    private void assertRejected(String eventId, String ts, String sig, String path, byte[] body) {
        assertThatThrownBy(() -> verifier.verify(eventId, ts, sig, path, body)).isInstanceOf(UnauthorizedException.class);
    }

    private static String sign(long ts, String path, byte[] body) {
        return TestWebhooks.sign(SECRET, String.valueOf(ts), path, body);
    }
}
