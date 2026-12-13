package rs.ac.uns.sep.team15.bank.crypto;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.crypto.config.CryptoProperties;
import rs.ac.uns.sep.team15.bank.crypto.guard.CryptoKeyGuard;

class CryptoKeyGuardTest {

    @Test
    void distinctKeysAreAccepted() {
        assertDoesNotThrow(() -> new CryptoKeyGuard(CryptoTestKeys.properties()));
    }

    @Test
    void duplicateKeysAreRejected() {
        String same = CryptoTestKeys.key(1);
        CryptoProperties duplicated = new CryptoProperties(
                same, CryptoTestKeys.key(2), CryptoTestKeys.key(3), same,
                CryptoTestKeys.key(5), CryptoTestKeys.key(6), CryptoTestKeys.key(7), CryptoTestKeys.key(13));
        assertThrows(IllegalStateException.class, () -> new CryptoKeyGuard(duplicated));
    }

    @Test
    void missingKeysAreLeftToTheServices() {
        CryptoProperties missing = new CryptoProperties(null, "", "", "", "", "", "", "");
        assertDoesNotThrow(() -> new CryptoKeyGuard(missing));
    }
}