package rs.ac.uns.sep.team15.bank.crypto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.crypto.config.CryptoProperties;
import rs.ac.uns.sep.team15.bank.crypto.service.PanHashService;

class PanHashServiceTest {

    private PanHashService service(int panHashKeyFill) {
        return new PanHashService(new CryptoProperties(
                CryptoTestKeys.key(1), CryptoTestKeys.key(2), CryptoTestKeys.key(3),
                CryptoTestKeys.key(panHashKeyFill), CryptoTestKeys.key(5), CryptoTestKeys.key(6), CryptoTestKeys.key(7),
                CryptoTestKeys.key(13)));
    }

    @Test
    void hashIsDeterministicAnd64HexChars() {
        PanHashService service = service(4);
        String hash = service.hash("4111111111111111");
        assertEquals(hash, service.hash("4111111111111111"));
        assertEquals(64, hash.length());
        assertTrue(hash.matches("[0-9a-f]{64}"));
    }

    @Test
    void differentPanGivesDifferentHash() {
        PanHashService service = service(4);
        assertNotEquals(service.hash("4111111111111111"), service.hash("4111111111111129"));
    }

    @Test
    void differentKeyGivesDifferentHash() {
        assertNotEquals(service(4).hash("4111111111111111"), service(7).hash("4111111111111111"));
    }
}