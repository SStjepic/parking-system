package rs.ac.uns.sep.team15.bank.employee.service;

import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeStatus;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;


@Service
public class AdminBootstrapService {

    public static final String DEV_INITIAL_PASSWORD = "DevPassword-Initial-2026";
    static final String ACTOR = "system:bootstrap";

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapService.class);
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final BankEmployeeRepository employees;
    private final PasswordPolicy policy;
    private final PasswordHasher hasher;
    private final AuditService audit;
    private final Environment environment;
    private final String email;
    private final String initialPassword;

    public AdminBootstrapService(BankEmployeeRepository employees, PasswordPolicy policy, PasswordHasher hasher,
                                 AuditService audit, Environment environment,
                                 @Value("${app.admin.email:}") String email,
                                 @Value("${app.admin.initial-password:}") String initialPassword) {
        this.employees = employees;
        this.policy = policy;
        this.hasher = hasher;
        this.audit = audit;
        this.environment = environment;
        this.email = email == null ? "" : email.trim();
        this.initialPassword = initialPassword == null ? "" : initialPassword;
    }

    public boolean ensureAdmin() {
        if (employees.existsByRole(EmployeeRole.ADMIN)) {
            return false;
        }
        if (email.isEmpty() || initialPassword.isEmpty()) {
            log.warn("No administrator exists and app.admin.email / app.admin.initial-password are not set; "
                    + "employees cannot be managed until they are");
            return false;
        }
        if (DEV_INITIAL_PASSWORD.equals(initialPassword)
                && !environment.acceptsProfiles(Profiles.of("dev", "test"))) {
            throw new IllegalStateException(
                    "The development administrator password must not be used outside the 'dev' and 'test' profiles");
        }
        if (!EMAIL.matcher(email).matches()) {
            throw new IllegalStateException("app.admin.email is not a valid e-mail address");
        }
        List<String> problems = policy.check(initialPassword, email);
        if (!problems.isEmpty()) {
            throw new IllegalStateException(
                    "app.admin.initial-password does not satisfy the password policy: " + problems);
        }

        BankEmployee admin = new BankEmployee();
        admin.setEmail(email);
        admin.setFullName("Administrator");
        admin.setRole(EmployeeRole.ADMIN);
        admin.setStatus(EmployeeStatus.ACTIVE);
        admin.setPasswordHash(hasher.hash(initialPassword));
        admin.setMustChangePassword(true);
        admin.setCreatedBy(ACTOR);
        admin.setCreatedAt(Instant.now());

        try {
            BankEmployee saved = employees.saveAndFlush(admin);
            audit.record(ACTOR, AuditAction.EMPLOYEE_CREATED, saved.getId().toString());
            log.info("Administrator account created for {}; the password must be changed at the first login",
                    saved.getEmail());
            return true;
        } catch (DataIntegrityViolationException e) {
            return false;
        }
    }
}