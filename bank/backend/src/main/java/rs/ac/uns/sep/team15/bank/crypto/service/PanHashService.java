package rs.ac.uns.sep.team15.bank.crypto.service;

import org.springframework.stereotype.Service;
import rs.ac.uns.sep.team15.bank.crypto.config.CryptoProperties;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

@Service
public class PanHashService {
    private static final String ALGORITHM = "HmacSHA256";

    private final byte[] key;

    public PanHashService(CryptoProperties properties) {
        this.key = KeyUtil.decode(properties.panHashKey(), "app.crypto.pan-hash-key");
    }

    public String hash(String pan) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(pan.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PAN hashing failed", e);
        }
    }
}
