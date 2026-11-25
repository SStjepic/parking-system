package rs.ac.uns.sep.team15.bank.crypto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Base64;

import org.junit.jupiter.api.Test;

class EncryptionServiceTest {

    static String key(int fill) {
        byte[] bytes = new byte[32];
        Arrays.fill(bytes, (byte) fill);
        return Base64.getEncoder().encodeToString(bytes);
    }

    static EncryptionService service(int fill) {
        return new EncryptionService(new CryptoProperties(key(fill), key(2), key(3)));
    }

    @Test
    void decryptReturnsOriginal() {
        EncryptionService service = service(1);
        String encrypted = service.encrypt("4111111111111111");
        assertEquals("4111111111111111", service.decrypt(encrypted));
    }

    @Test
    void sameInputGivesDifferentCiphertext() {
        EncryptionService service = service(1);
        assertNotEquals(service.encrypt("4111111111111111"), service.encrypt("4111111111111111"));
    }

    @Test
    void ciphertextDoesNotContainPlainText() {
        assertEquals(false, service(1).encrypt("4111111111111111").contains("4111111111111111"));
    }

    @Test
    void tamperedCiphertextIsRejected() {
        EncryptionService service = service(1);
        String[] parts = service.encrypt("secret").split(":");
        byte[] cipherText = Base64.getDecoder().decode(parts[2]);
        cipherText[0] ^= 1;
        String tampered = parts[0] + ":" + parts[1] + ":" + Base64.getEncoder().encodeToString(cipherText);
        assertThrows(IllegalArgumentException.class, () -> service.decrypt(tampered));
    }

    @Test
    void wrongKeyIsRejected() {
        String encrypted = service(1).encrypt("secret");
        assertThrows(IllegalArgumentException.class, () -> service(9).decrypt(encrypted));
    }

    @Test
    void unknownFormatIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> service(1).decrypt("garbage"));
        assertThrows(IllegalArgumentException.class, () -> service(1).decrypt(null));
    }

    @Test
    void shortOrMissingKeyFailsAtStartup() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        assertThrows(IllegalStateException.class,
                () -> new EncryptionService(new CryptoProperties(shortKey, key(2), key(3))));
        assertThrows(IllegalStateException.class,
                () -> new EncryptionService(new CryptoProperties("", key(2), key(3))));
        assertThrows(IllegalStateException.class,
                () -> new EncryptionService(new CryptoProperties("not base64!!", key(2), key(3))));
    }
}