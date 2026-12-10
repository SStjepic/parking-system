package rs.ac.uns.sep.team15.bank.crypto.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Service;
import rs.ac.uns.sep.team15.bank.crypto.config.CryptoProperties;

@Service
public class EncryptionService {

    private static final String VERSION = "v1";
    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;

    private final Map<EncryptionPurpose, SecretKey> keys = new EnumMap<>(EncryptionPurpose.class);
    private final SecureRandom random = new SecureRandom();

    public EncryptionService(CryptoProperties properties) {
        keys.put(EncryptionPurpose.CARD_PAN,
                aesKey(properties.panEncryptionKey(), "app.crypto.pan-encryption-key"));
        keys.put(EncryptionPurpose.MERCHANT_HMAC_KEY,
                aesKey(properties.merchantKeyEncryptionKey(), "app.crypto.merchant-key-encryption-key"));
        keys.put(EncryptionPurpose.EMPLOYEE_TOTP_SECRET,
                aesKey(properties.totpEncryptionKey(), "app.crypto.totp-encryption-key"));
        keys.put(EncryptionPurpose.CUSTOMER_TOTP_SECRET,
                aesKey(properties.customerTotpEncryptionKey(), "app.crypto.customer-totp-encryption-key"));
        SecretKey customerPiiKey = aesKey(properties.customerPiiEncryptionKey(), "app.crypto.customer-pii-encryption-key");
        keys.put(EncryptionPurpose.CUSTOMER_JMBG, customerPiiKey);
        keys.put(EncryptionPurpose.CUSTOMER_DOCUMENT_NUMBER, customerPiiKey);
        keys.put(EncryptionPurpose.EMPLOYEE_JMBG, customerPiiKey);
        keys.put(EncryptionPurpose.EMPLOYEE_DOCUMENT_NUMBER, customerPiiKey);
    }

    public String encrypt(EncryptionPurpose purpose, String context, String plainText) {
        requireContext(context);
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keys.get(purpose), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            cipher.updateAAD(aad(purpose, context));
            byte[] cipherText = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            Base64.Encoder encoder = Base64.getEncoder();
            return VERSION + ":" + encoder.encodeToString(iv) + ":" + encoder.encodeToString(cipherText);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    public String decrypt(EncryptionPurpose purpose, String context, String payload) {
        requireContext(context);
        if (payload == null) {
            throw new IllegalArgumentException("Unsupported ciphertext format");
        }
        String[] parts = payload.split(":");
        if (parts.length != 3 || !VERSION.equals(parts[0])) {
            throw new IllegalArgumentException("Unsupported ciphertext format");
        }
        try {
            byte[] iv = Base64.getDecoder().decode(parts[1]);
            byte[] cipherText = Base64.getDecoder().decode(parts[2]);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, keys.get(purpose), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            cipher.updateAAD(aad(purpose, context));
            return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Decryption failed");
        }
    }

    private static SecretKey aesKey(String base64Key, String propertyName) {
        return new SecretKeySpec(KeyUtil.decode(base64Key, propertyName), "AES");
    }

    private static byte[] aad(EncryptionPurpose purpose, String context) {
        return (purpose.name() + "|" + context).getBytes(StandardCharsets.UTF_8);
    }

    private static void requireContext(String context) {
        if (context == null || context.isBlank()) {
            throw new IllegalArgumentException("Encryption context must not be blank");
        }
    }
}