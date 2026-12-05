package rs.ac.uns.sep.team15.bank.crypto.service;

import java.util.Base64;

public final class KeyUtil {
    private static final int KEY_LENGTH_BYTES = 32;

    private KeyUtil() {
    }

    static byte[] decode(String base64Key, String propertyName) {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalStateException("Missing crypto key: " + propertyName);
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(propertyName + " is not valid Base64");
        }
        if (key.length != KEY_LENGTH_BYTES) {
            throw new IllegalStateException(propertyName + " must be exactly 32 bytes");
        }
        return key;
    }
}
