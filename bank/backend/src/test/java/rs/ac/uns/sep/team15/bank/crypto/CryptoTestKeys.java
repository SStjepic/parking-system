package rs.ac.uns.sep.team15.bank.crypto;

import rs.ac.uns.sep.team15.bank.crypto.config.CryptoProperties;

import java.util.Arrays;
import java.util.Base64;

final class CryptoTestKeys {

    private CryptoTestKeys() {
    }

    static String key(int fill) {
        byte[] bytes = new byte[32];
        Arrays.fill(bytes, (byte) fill);
        return Base64.getEncoder().encodeToString(bytes);
    }

    static CryptoProperties properties() {
        return new CryptoProperties(key(1), key(2), key(3), key(4), key(5), key(11), key(12), key(13));
    }
}