package rs.ac.uns.sep.team15.bank.employee;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.stereotype.Component;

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

    public EmployeeFixtures(BankEmployeeRepository employees, PasswordHasher hasher, TokenService tokens) {
        this.employees = employees;
        this.hasher = hasher;
        this.tokens = tokens;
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

    public String token(BankEmployee employee, TokenPhase phase) {
        return tokens.issue(employee, phase).token();
    }
}