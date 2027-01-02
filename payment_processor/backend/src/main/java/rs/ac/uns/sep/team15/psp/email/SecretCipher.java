package rs.ac.uns.sep.team15.psp.email;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import rs.ac.uns.sep.team15.psp.common.security.AesGcmCipher;

@Component
public class SecretCipher {

    private final AesGcmCipher cipher;

    public SecretCipher(@Value("${psp.crypto.outbox-key}") String base64Key) {
        cipher = new AesGcmCipher(base64Key, "PSP_OUTBOX_KEY", "outbox secret");
    }

    public String encrypt(String plain) {
        return cipher.encrypt(plain);
    }

    public String decrypt(String token) {
        return cipher.decrypt(token);
    }
}