package rs.ac.uns.sep.team15.bank.auth.mfa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.OptionalLong;

import org.junit.jupiter.api.Test;

class TotpServiceTest {

    private static final String RFC_SECRET =
            Base32.encode("12345678901234567890".getBytes(StandardCharsets.US_ASCII));

    private static final String[] RFC4226_CODES = {
            "755224", "287082", "359152", "969429", "338314", "254676", "287922", "162583", "399871", "520489"};

    private static TotpService at(long epochSeconds) {
        return new TotpService(Clock.fixed(Instant.ofEpochSecond(epochSeconds), ZoneOffset.UTC), "SEP Bank");
    }

    @Test
    void theRfcSecretHasTheDocumentedBase32Form() {
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", RFC_SECRET);
    }

    @Test
    void matchesTheRfc4226CounterVectors() {
        TotpService service = at(0);
        for (int counter = 0; counter < RFC4226_CODES.length; counter++) {
            assertEquals(RFC4226_CODES[counter], service.codeAt(RFC_SECRET, counter), "counter " + counter);
        }
    }

    @Test
    void matchesTheRfc6238TimeVectorsTruncatedToSixDigits() {
        long[] times = {59L, 1111111109L, 1111111111L, 1234567890L, 2000000000L};
        String[] codes = {"287082", "081804", "050471", "005924", "279037"};
        for (int i = 0; i < times.length; i++) {
            TotpService service = at(times[i]);
            assertEquals(codes[i], service.codeAt(RFC_SECRET, service.currentStep()), "time " + times[i]);
        }
    }

    @Test
    void acceptsTheCurrentCodeAndReportsItsStep() {
        assertEquals(OptionalLong.of(1), at(59).matchingStep(RFC_SECRET, "287082"));
    }

    @Test
    void toleratesOneStepOfClockDriftInEitherDirection() {
        TotpService service = at(59);
        assertEquals(OptionalLong.of(0), service.matchingStep(RFC_SECRET, "755224"));
        assertEquals(OptionalLong.of(2), service.matchingStep(RFC_SECRET, "359152"));
    }

    @Test
    void refusesCodesOutsideTheWindow() {
        assertEquals(OptionalLong.empty(), at(59).matchingStep(RFC_SECRET, "969429"));
    }

    @Test
    void refusesMalformedCodes() {
        TotpService service = at(59);
        for (String bad : new String[]{null, "", "12345", "1234567", "abcdef", " 287082", "287 082"}) {
            assertEquals(OptionalLong.empty(), service.matchingStep(RFC_SECRET, bad), "code: " + bad);
        }
    }

    @Test
    void generatesDistinctTwentyByteSecrets() {
        TotpService service = at(0);
        String first = service.newSecret();
        String second = service.newSecret();
        assertNotEquals(first, second);
        assertEquals(32, first.length());
        assertEquals(20, Base32.decode(first).length);
    }

    @Test
    void buildsTheUriAnAuthenticatorAppScans() {
        String uri = at(0).otpauthUri("ana@bank.example", "ABCDEFGH");
        assertEquals("otpauth://totp/SEP%20Bank:ana%40bank.example?secret=ABCDEFGH&issuer=SEP%20Bank"
                + "&algorithm=SHA1&digits=6&period=30", uri);
        assertTrue(uri.startsWith("otpauth://totp/"));
    }
}