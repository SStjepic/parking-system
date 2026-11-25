package rs.ac.uns.sep.team15.bank.crypto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class CvvServiceTest {

    private final CvvService service = new CvvService(new CryptoProperties(
            EncryptionServiceTest.key(1), EncryptionServiceTest.key(2), EncryptionServiceTest.key(3)));

    @Test
    void cvvHasThreeDigitsAndIsDeterministic() {
        String cvv = service.derive("4111111111111111", 12, 2028);
        assertTrue(cvv.matches("\\d{3}"));
        assertEquals(cvv, service.derive("4111111111111111", 12, 2028));
    }

    @Test
    void verifyAcceptsDerivedCvvOnly() {
        String cvv = service.derive("4111111111111111", 12, 2028);
        assertTrue(service.verify("4111111111111111", 12, 2028, cvv));
        String other = String.format("%03d", (Integer.parseInt(cvv) + 1) % 1000);
        assertFalse(service.verify("4111111111111111", 12, 2028, other));
    }

    @Test
    void verifyRejectsMalformedInput() {
        assertFalse(service.verify("4111111111111111", 12, 2028, null));
        assertFalse(service.verify("4111111111111111", 12, 2028, "12"));
        assertFalse(service.verify("4111111111111111", 12, 2028, "abc"));
        assertFalse(service.verify("4111111111111111", 12, 2028, "1234"));
    }

    @Test
    void cvvDependsOnPanAndExpiry() {
        Set<String> byPan = new HashSet<>();
        Set<String> byExpiry = new HashSet<>();
        for (int i = 0; i < 20; i++) {
            byPan.add(service.derive("41111111111111" + String.format("%02d", i), 12, 2028));
            byExpiry.add(service.derive("4111111111111111", (i % 12) + 1, 2025 + (i / 12)));
        }
        assertTrue(byPan.size() > 1);
        assertTrue(byExpiry.size() > 1);
    }
}