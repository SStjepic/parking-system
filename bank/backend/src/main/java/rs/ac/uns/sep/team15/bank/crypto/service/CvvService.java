package rs.ac.uns.sep.team15.bank.crypto.service;

import org.springframework.stereotype.Service;
import rs.ac.uns.sep.team15.bank.crypto.config.CryptoProperties;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

@Service
public class CvvService {
    private static final String ALGORITHM = "HmacSHA256";

    private final byte[] key;

    public CvvService(CryptoProperties properties) {
        this.key = KeyUtil.decode(properties.cvvKey(), "app.crypto.cvv-key");
    }

    public String derive(String pan, int month, int year) {
        try {
            String data = pan + String.format("%02d%02d", month, year % 100) + "101";
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            byte[] digest = mac.doFinal(data.getBytes(StandardCharsets.US_ASCII));
            int value = ByteBuffer.wrap(digest, 0, 4).getInt() & 0x7fffffff;
            return String.format("%03d", value % 1000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("CVV derivation failed", e);
        }
    }

    public boolean verify(String pan, int month, int year, String enteredCvv) {
        if (enteredCvv == null || !enteredCvv.matches("\\d{3}")) {
            return false;
        }
        byte[] expected = derive(pan, month, year).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = enteredCvv.getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }
}
