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
public class EmployeePiiService {

    private static final String HASH_ALGORITHM = "HmacSHA256";

    private final EncryptionService encryption;
    private final byte[] jmbgHashKey;

    public EmployeePiiService(CryptoProperties properties, EncryptionService encryption) {
        this.encryption = encryption;
        this.jmbgHashKey = KeyUtil.decode(properties.customerPiiHashKey(), "app.crypto.customer-pii-hash-key");
    }

    public String encryptJmbg(UUID employeeId, String jmbg) {
        return encryption.encrypt(EncryptionPurpose.EMPLOYEE_JMBG, employeeId.toString(), jmbg);
    }

    public String encryptDocumentNumber(UUID employeeId, String documentNumber) {
        return encryption.encrypt(EncryptionPurpose.EMPLOYEE_DOCUMENT_NUMBER, employeeId.toString(), documentNumber);
    }

    public String hashJmbg(String jmbg) {
        try {
            Mac mac = Mac.getInstance(HASH_ALGORITHM);
            mac.init(new SecretKeySpec(jmbgHashKey, HASH_ALGORITHM));
            byte[] domainSeparatedJmbg = ("employee:" + jmbg).getBytes(StandardCharsets.US_ASCII);
            return HexFormat.of().formatHex(mac.doFinal(domainSeparatedJmbg));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Employee identity hashing failed", exception);
        }
    }
}