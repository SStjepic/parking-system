package rs.ac.uns.sep.team15.bank.crypto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PanHashServiceTest {

    private PanHashService service(int fill) {
        return new PanHashService(new CryptoProperties(
                EncryptionServiceTest.key(1), EncryptionServiceTest.key(fill), EncryptionServiceTest.key(3)));
    }

    @Test
    void hashIsDeterministicAnd64HexChars() {
        PanHashService service = service(2);
        String hash = service.hash("4111111111111111");
        assertEquals(hash, service.hash("4111111111111111"));
        assertEquals(64, hash.length());
        assertTrue(hash.matches("[0-9a-f]{64}"));
    }

    @Test
    void differentPanGivesDifferentHash() {
        PanHashService service = service(2);
        assertNotEquals(service.hash("4111111111111111"), service.hash("4111111111111129"));
    }

    @Test
    void differentKeyGivesDifferentHash() {
        assertNotEquals(service(2).hash("4111111111111111"), service(7).hash("4111111111111111"));
    }
}