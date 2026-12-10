package rs.ac.uns.sep.team15.bank.crypto.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Service;
import rs.ac.uns.sep.team15.bank.crypto.config.CryptoProperties;

@Service
public class CustomerPiiService {

    private static final String HASH_ALGORITHM = "HmacSHA256";

    private final EncryptionService encryption;
    private final byte[] jmbgHashKey;

    public CustomerPiiService(CryptoProperties properties, EncryptionService encryption) {
        this.encryption = encryption;
        this.jmbgHashKey = KeyUtil.decode(properties.customerPiiHashKey(), "app.crypto.customer-pii-hash-key");
    }

    public String encryptJmbg(UUID customerId, String jmbg) {
        return encryption.encrypt(EncryptionPurpose.CUSTOMER_JMBG, customerId.toString(), jmbg);
    }

    public String encryptDocumentNumber(UUID customerId, String documentNumber) {
        return encryption.encrypt(EncryptionPurpose.CUSTOMER_DOCUMENT_NUMBER, customerId.toString(), documentNumber);
    }

    public String hashJmbg(String jmbg) {
        try {
            Mac mac = Mac.getInstance(HASH_ALGORITHM);
            mac.init(new SecretKeySpec(jmbgHashKey, HASH_ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(jmbg.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Customer identity hashing failed", exception);
        }
    }
}