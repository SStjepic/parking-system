package rs.ac.uns.sep.team15.bank.employee;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import rs.ac.uns.sep.team15.bank.auth.mfa.TotpService;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;
import rs.ac.uns.sep.team15.bank.employee.security.TokenService;
import rs.ac.uns.sep.team15.bank.employee.service.PasswordHasher;

@Component
public class EmployeeFixtures {

    public static final String PASSWORD = "Correct-Horse-9-Battery";

    private final BankEmployeeRepository employees;
    private final PasswordHasher hasher;
    private final TokenService tokens;
    private final EncryptionService encryption;
    private final TotpService totp;

    public EmployeeFixtures(BankEmployeeRepository employees, PasswordHasher hasher, TokenService tokens,
                            EncryptionService encryption, TotpService totp) {
        this.employees = employees;
        this.hasher = hasher;
        this.tokens = tokens;
        this.encryption = encryption;
        this.totp = totp;
    }

    public void reset() {
        employees.deleteAll();
    }

    public BankEmployee employee(EmployeeRole role, boolean mustChangePassword, boolean mfaEnabled) {
        BankEmployee employee = new BankEmployee();
        employee.setEmail("emp-" + UUID.randomUUID() + "@bank.example");
        employee.setFullName("Test Employee");
        employee.setRole(role);
        employee.setPasswordHash(hasher.hash(PASSWORD));
        employee.setMustChangePassword(mustChangePassword);
        if (!mustChangePassword) {
            employee.setPasswordChangedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
        }
        if (mfaEnabled) {
            employee.setTotpSecretCiphertext("v1:iv:cipher");
            employee.setMfaEnabled(true);
        }
        employee.setCreatedBy("test");
        return employees.saveAndFlush(employee);
    }

    public BankEmployee enrolled(EmployeeRole role) {
        BankEmployee saved = employee(role, false, false);
        saved.setTotpSecretCiphertext(encryption.encrypt(
                EncryptionPurpose.EMPLOYEE_TOTP_SECRET, saved.getId().toString(), totp.newSecret()));
        saved.setMfaEnabled(true);
        return employees.saveAndFlush(saved);
    }

    public String token(BankEmployee employee, TokenPhase phase) {
        return tokens.issue(employee, phase).token();
    }

    public String secretOf(UUID employeeId) {
        BankEmployee employee = employees.findById(employeeId).orElseThrow();
        return encryption.decrypt(EncryptionPurpose.EMPLOYEE_TOTP_SECRET, employeeId.toString(),
                employee.getTotpSecretCiphertext());
    }

    public String code(UUID employeeId, int stepOffset) {
        return totp.codeAt(secretOf(employeeId), totp.currentStep() + stepOffset);
    }

    public String wrongCode(UUID employeeId) {
        String secret = secretOf(employeeId);
        long now = totp.currentStep();
        Set<String> nearby = new HashSet<>();
        for (long step = now - 2; step <= now + 2; step++) {
            nearby.add(totp.codeAt(secret, step));
        }
        for (int candidate = 0; ; candidate++) {
            String code = String.format(Locale.ROOT, "%06d", candidate);
            if (!nearby.contains(code)) {
                return code;
            }
        }
    }
}