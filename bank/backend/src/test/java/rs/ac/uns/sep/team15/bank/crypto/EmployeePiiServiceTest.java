package rs.ac.uns.sep.team15.bank.crypto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.bank.crypto.config.CryptoProperties;
import rs.ac.uns.sep.team15.bank.crypto.service.EmployeePiiService;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;

class EmployeePiiServiceTest {

    private static final String JMBG = "0201990123450";

    private static CryptoProperties properties() {
        return new CryptoProperties(
                CryptoTestKeys.key(1), CryptoTestKeys.key(2), CryptoTestKeys.key(3), CryptoTestKeys.key(4),
                CryptoTestKeys.key(5), CryptoTestKeys.key(11), CryptoTestKeys.key(9), CryptoTestKeys.key(13));
    }

    @Test
    void hashesJmbgDeterministicallyWithEmployeeDomainSeparation() {
        CryptoProperties properties = properties();
        EmployeePiiService employees = new EmployeePiiService(properties, new EncryptionService(properties));

        String hash = employees.hashJmbg(JMBG);

        assertEquals(64, hash.length());
        assertFalse(hash.contains(JMBG));
        assertEquals(hash, employees.hashJmbg(JMBG));
    }

    @Test
    void encryptsIdentityValuesUsingEmployeeUuidAndPurpose() {
        CryptoProperties properties = properties();
        EncryptionService encryption = new EncryptionService(properties);
        EmployeePiiService employees = new EmployeePiiService(properties, encryption);
        UUID employeeId = UUID.randomUUID();
        String jmbgCiphertext = employees.encryptJmbg(employeeId, JMBG);
        String documentCiphertext = employees.encryptDocumentNumber(employeeId, "AB123456");

        assertFalse(jmbgCiphertext.contains(JMBG));
        assertFalse(documentCiphertext.contains("AB123456"));
        assertEquals(JMBG, encryption.decrypt(EncryptionPurpose.EMPLOYEE_JMBG,
                employeeId.toString(), jmbgCiphertext));
        assertEquals("AB123456", encryption.decrypt(EncryptionPurpose.EMPLOYEE_DOCUMENT_NUMBER,
                employeeId.toString(), documentCiphertext));
        assertNotEquals(employees.hashJmbg(JMBG), new rs.ac.uns.sep.team15.bank.crypto.service.CustomerPiiService(
                properties, encryption).hashJmbg(JMBG));
    }
}