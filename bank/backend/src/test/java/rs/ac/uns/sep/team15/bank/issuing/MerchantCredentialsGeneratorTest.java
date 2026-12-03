package rs.ac.uns.sep.team15.bank.issuing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.issuing.generator.MerchantCredentialsGenerator;

class MerchantCredentialsGeneratorTest {

    private final MerchantCredentialsGenerator generator = new MerchantCredentialsGenerator();

    @Test
    void merchantIdHasExpectedFormat() {
        assertTrue(generator.generateMerchantId().matches("MRC-[A-Z2-7]{12}"));
    }

    @Test
    void hmacKeyDecodesToThirtyTwoBytes() {
        byte[] key = Base64.getDecoder().decode(generator.generateHmacKey());
        assertEquals(32, key.length);
    }

    @Test
    void valuesAreUnique() {
        Set<String> ids = new HashSet<>();
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            assertTrue(ids.add(generator.generateMerchantId()));
            assertTrue(keys.add(generator.generateHmacKey()));
        }
    }
}