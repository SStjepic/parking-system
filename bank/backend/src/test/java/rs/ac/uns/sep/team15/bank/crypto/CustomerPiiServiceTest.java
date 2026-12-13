package rs.ac.uns.sep.team15.bank.crypto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.bank.crypto.config.CryptoProperties;
import rs.ac.uns.sep.team15.bank.crypto.service.CustomerPiiService;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;

class CustomerPiiServiceTest {

    private static final String JMBG = "0201990123450";

    private CustomerPiiService service(int hashKey) {
        CryptoProperties properties = new CryptoProperties(
                CryptoTestKeys.key(1), CryptoTestKeys.key(2), CryptoTestKeys.key(3), CryptoTestKeys.key(4),
                CryptoTestKeys.key(5), CryptoTestKeys.key(11), CryptoTestKeys.key(hashKey), CryptoTestKeys.key(13));
        return new CustomerPiiService(properties, new EncryptionService(properties));
    }

    @Test
    void jmbgDigestIsDeterministicAndDoesNotExposeTheIdentifier() {
        CustomerPiiService pii = service(9);

        String digest = pii.hashJmbg(JMBG);

        assertEquals(64, digest.length());
        assertTrue(digest.matches("[0-9a-f]{64}"));
        assertNotEquals(JMBG, digest);
        assertEquals(digest, pii.hashJmbg(JMBG));
    }

    @Test
    void jmbgDigestDependsOnItsDedicatedKey() {
        assertNotEquals(service(9).hashJmbg(JMBG), service(10).hashJmbg(JMBG));
    }
}