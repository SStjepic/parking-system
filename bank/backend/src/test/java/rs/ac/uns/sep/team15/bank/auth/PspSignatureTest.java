package rs.ac.uns.sep.team15.bank.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.auth.signature.PspSignature;

class PspSignatureTest {

    private static final byte[] KEY = "dev-only-hmac-psp-key-32-bytes!!".getBytes(StandardCharsets.US_ASCII);
    private static final String TIMESTAMP = "1795600800";

    private static final String INIT_BODY =
            "{\"merchantId\":\"MRC-DEV-PSP\",\"sellerTaxId\":\"100000016\",\"amount\":\"10.00\","
                    + "\"currency\":\"EUR\",\"stan\":\"STAN-0001\",\"pspTimestamp\":\"2026-11-25T09:00:00Z\","
                    + "\"method\":\"CARD\",\"returnUrl\":\"http://localhost:5173/payments/return\"}";

    private static final String STATUS_TARGET =
            "/api/bank/payments/status?merchantId=MRC-DEV-PSP&stan=STAN-0001&pspTimestamp=2026-11-25T09:00:00Z";

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void initRequestMatchesTheContractVector() {
        assertEquals("55d28852cb46fa41ae3eb938da919019f5d71eca14fb0fd6bff232f17c8a09e4",
                PspSignature.sign(KEY, TIMESTAMP, "POST", "/api/bank/payments", bytes(INIT_BODY)));
    }

    @Test
    void statusRequestMatchesTheContractVector() {
        assertEquals("c904d52c8311e295b47265e037277b45d422eefa0ae8050dfbcb0316c806d19f",
                PspSignature.sign(KEY, TIMESTAMP, "GET", STATUS_TARGET, new byte[0]));
    }

    @Test
    void signatureIsLowercaseHexOf64Characters() {
        String signature = PspSignature.sign(KEY, TIMESTAMP, "POST", "/api/bank/payments", bytes(INIT_BODY));
        assertTrue(signature.matches("[0-9a-f]{64}"));
    }

    @Test
    void everyPartOfTheRequestChangesTheSignature() {
        String base = PspSignature.sign(KEY, TIMESTAMP, "POST", "/api/bank/payments", bytes(INIT_BODY));
        assertNotEquals(base, PspSignature.sign(KEY, "1795600801", "POST", "/api/bank/payments", bytes(INIT_BODY)));
        assertNotEquals(base, PspSignature.sign(KEY, TIMESTAMP, "GET", "/api/bank/payments", bytes(INIT_BODY)));
        assertNotEquals(base, PspSignature.sign(KEY, TIMESTAMP, "POST", "/api/bank/payments/x", bytes(INIT_BODY)));
        assertNotEquals(base, PspSignature.sign(KEY, TIMESTAMP, "POST", "/api/bank/payments",
                bytes(INIT_BODY.replace("10.00", "10.01"))));
        assertNotEquals(base, PspSignature.sign("another-key-another-key-another!".getBytes(StandardCharsets.US_ASCII),
                TIMESTAMP, "POST", "/api/bank/payments", bytes(INIT_BODY)));
    }

    @Test
    void verifyAcceptsOnlyTheExactSignature() {
        String signature = PspSignature.sign(KEY, TIMESTAMP, "POST", "/api/bank/payments", bytes(INIT_BODY));
        assertTrue(PspSignature.verify(KEY, TIMESTAMP, "POST", "/api/bank/payments", bytes(INIT_BODY), signature));
        assertFalse(PspSignature.verify(KEY, TIMESTAMP, "POST", "/api/bank/payments", bytes(INIT_BODY),
                signature.toUpperCase()));
        assertFalse(PspSignature.verify(KEY, TIMESTAMP, "POST", "/api/bank/payments", bytes(INIT_BODY),
                signature.substring(1)));
        assertFalse(PspSignature.verify(KEY, TIMESTAMP, "POST", "/api/bank/payments", bytes(INIT_BODY), ""));
        assertFalse(PspSignature.verify(KEY, TIMESTAMP, "POST", "/api/bank/payments", bytes(INIT_BODY), null));
    }
}