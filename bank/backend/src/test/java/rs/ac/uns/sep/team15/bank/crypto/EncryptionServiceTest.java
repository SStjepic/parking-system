package rs.ac.uns.sep.team15.bank.crypto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Base64;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.crypto.config.CryptoProperties;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;

class EncryptionServiceTest {

    private static final String PAN = "4111111111111111";

    private final EncryptionService service = new EncryptionService(CryptoTestKeys.properties());

    @Test
    void decryptReturnsOriginal() {
        String encrypted = service.encrypt(EncryptionPurpose.CARD_PAN, "hash-1", PAN);
        assertEquals(PAN, service.decrypt(EncryptionPurpose.CARD_PAN, "hash-1", encrypted));
    }

    @Test
    void sameInputGivesDifferentCiphertext() {
        assertNotEquals(
                service.encrypt(EncryptionPurpose.CARD_PAN, "hash-1", PAN),
                service.encrypt(EncryptionPurpose.CARD_PAN, "hash-1", PAN));
    }

    @Test
    void ciphertextDoesNotContainPlainText() {
        assertFalse(service.encrypt(EncryptionPurpose.CARD_PAN, "hash-1", PAN).contains(PAN));
    }

    @Test
    void ciphertextMovedToAnotherRowIsRejected() {
        String encrypted = service.encrypt(EncryptionPurpose.CARD_PAN, "hash-1", PAN);
        assertThrows(IllegalArgumentException.class,
                () -> service.decrypt(EncryptionPurpose.CARD_PAN, "hash-2", encrypted));
    }

    @Test
    void ciphertextUsedForAnotherPurposeIsRejected() {
        String encrypted = service.encrypt(EncryptionPurpose.CARD_PAN, "same-context", PAN);
        assertThrows(IllegalArgumentException.class,
                () -> service.decrypt(EncryptionPurpose.MERCHANT_HMAC_KEY, "same-context", encrypted));
    }

    @Test
    void tamperedCiphertextIsRejected() {
        String[] parts = service.encrypt(EncryptionPurpose.CARD_PAN, "hash-1", PAN).split(":");
        byte[] cipherText = Base64.getDecoder().decode(parts[2]);
        cipherText[0] ^= 1;
        String tampered = parts[0] + ":" + parts[1] + ":" + Base64.getEncoder().encodeToString(cipherText);
        assertThrows(IllegalArgumentException.class,
                () -> service.decrypt(EncryptionPurpose.CARD_PAN, "hash-1", tampered));
    }

    @Test
    void wrongKeyIsRejected() {
        EncryptionService other = new EncryptionService(new CryptoProperties(
                CryptoTestKeys.key(9), CryptoTestKeys.key(2), CryptoTestKeys.key(3),
                CryptoTestKeys.key(4), CryptoTestKeys.key(5), CryptoTestKeys.key(6), CryptoTestKeys.key(7),
                CryptoTestKeys.key(13)));
        String encrypted = service.encrypt(EncryptionPurpose.CARD_PAN, "hash-1", PAN);
        assertThrows(IllegalArgumentException.class,
                () -> other.decrypt(EncryptionPurpose.CARD_PAN, "hash-1", encrypted));
    }

    @Test
    void unknownFormatIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.decrypt(EncryptionPurpose.CARD_PAN, "hash-1", "garbage"));
        assertThrows(IllegalArgumentException.class,
                () -> service.decrypt(EncryptionPurpose.CARD_PAN, "hash-1", null));
    }

    @Test
    void blankContextIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.encrypt(EncryptionPurpose.CARD_PAN, "", PAN));
        assertThrows(IllegalArgumentException.class,
                () -> service.encrypt(EncryptionPurpose.CARD_PAN, null, PAN));
        assertThrows(IllegalArgumentException.class,
                () -> service.decrypt(EncryptionPurpose.CARD_PAN, " ", "v1:a:b"));
    }

    @Test
    void invalidKeyFailsAtStartupForEveryPurpose() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        String good2 = CryptoTestKeys.key(2);
        String good3 = CryptoTestKeys.key(3);
        String good1 = CryptoTestKeys.key(1);
        String good4 = CryptoTestKeys.key(4);
        String good5 = CryptoTestKeys.key(5);
        String good6 = CryptoTestKeys.key(6);
        String good7 = CryptoTestKeys.key(7);
        String good8 = CryptoTestKeys.key(13);

        assertThrows(IllegalStateException.class, () -> new EncryptionService(
                new CryptoProperties(shortKey, good2, good3, good4, good5, good6, good7, good8)));
        assertThrows(IllegalStateException.class, () -> new EncryptionService(
                new CryptoProperties(good1, "", good3, good4, good5, good6, good7, good8)));
        assertThrows(IllegalStateException.class, () -> new EncryptionService(
                new CryptoProperties(good1, good2, "not base64!!", good4, good5, good6, good7, good8)));
        assertThrows(IllegalStateException.class, () -> new EncryptionService(
                new CryptoProperties(good1, good2, null, good4, good5, good6, good7, good8)));
    }
}