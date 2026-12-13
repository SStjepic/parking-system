package rs.ac.uns.sep.team15.bank.employee.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.bank.crypto.service.EmployeePiiService;
import rs.ac.uns.sep.team15.bank.employee.dto.CreateEmployeeRequest;
import rs.ac.uns.sep.team15.bank.employee.dto.CreatedEmployeeResponse;
import rs.ac.uns.sep.team15.bank.employee.dto.EmployeeAdminView;
import rs.ac.uns.sep.team15.bank.employee.dto.TemporaryPasswordResponse;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeStatus;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.issuing.generator.TemporaryPasswordGenerator;

@Service
public class EmployeeAdminService {

    private static final int PASSWORD_GENERATION_ATTEMPTS = 16;

    private final BankEmployeeRepository employees;
    private final PasswordHasher hasher;
    private final PasswordPolicy passwordPolicy;
    private final TemporaryPasswordGenerator passwords;
    private final EmployeeStepUpService stepUp;
    private final EmployeePiiService pii;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;

    public EmployeeAdminService(BankEmployeeRepository employees, PasswordHasher hasher,
                                PasswordPolicy passwordPolicy, TemporaryPasswordGenerator passwords,
                                EmployeeStepUpService stepUp, EmployeePiiService pii, AuditService audit, Clock clock,
                                PlatformTransactionManager transactionManager) {
        this.employees = employees;
        this.hasher = hasher;
        this.passwordPolicy = passwordPolicy;
        this.passwords = passwords;
        this.stepUp = stepUp;
        this.pii = pii;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public List<EmployeeAdminView> list() {
        return employees.findAllByOrderByEmailAsc().stream().map(EmployeeAdminService::view).toList();
    }

    public CreatedEmployeeResponse create(EmployeePrincipal admin, String code, CreateEmployeeRequest request) {
        stepUp.requireFreshCode(admin, code);
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String jmbgHash = pii.hashJmbg(request.jmbg().trim());
        String temporaryPassword = newTemporaryPassword(email, null);
        try {
            return tx.execute(status -> {
                if (employees.existsByEmail(email) || employees.existsByJmbgHash(jmbgHash)) {
                    throw new ConflictException("An employee with this email or JMBG already exists");
                }
                BankEmployee employee = new BankEmployee();
                employee.setEmail(email);
                String firstName = request.firstName().trim();
                String lastName = request.lastName().trim();
                employee.setFirstName(firstName);
                employee.setLastName(lastName);
                employee.setFullName(firstName + " " + lastName);
                employee.setJmbgHash(jmbgHash);
                employee.setDateOfBirth(request.dateOfBirth());
                employee.setNationality(request.nationality().trim());
                employee.setCountry(request.country().trim());
                employee.setCity(request.city().trim());
                employee.setStreet(request.street().trim());
                employee.setStreetNumber(request.streetNumber().trim());
                employee.setPostalCode(request.postalCode().trim());
                employee.setPhoneNumber(request.phoneNumber().trim());
                employee.setIdentificationDocumentType(request.identificationDocumentType());
                employee.setIdentificationDocumentExpiryDate(request.identificationDocumentExpiryDate());
                employee.setRole(EmployeeRole.EMPLOYEE);
                employee.setStatus(EmployeeStatus.ACTIVE);
                employee.setPasswordHash(hasher.hash(temporaryPassword));
                employee.setMustChangePassword(true);
                employee.setCreatedBy(AuditActor.employee(admin.id().toString()));
                employee.setCreatedAt(clock.instant());
                BankEmployee saved = employees.saveAndFlush(employee);
                saved.setJmbgCiphertext(pii.encryptJmbg(saved.getId(), request.jmbg().trim()));
                saved.setIdentificationDocumentNumberCiphertext(
                        pii.encryptDocumentNumber(saved.getId(), request.identificationDocumentNumber().trim()));
                saved = employees.saveAndFlush(saved);
                audit.record(AuditActor.employee(admin.id().toString()), AuditAction.EMPLOYEE_CREATED,
                        saved.getId().toString());
                return new CreatedEmployeeResponse(view(saved), temporaryPassword);
            });
        } catch (DataIntegrityViolationException exception) {
            throw new ConflictException("An employee with this email or JMBG already exists");
        }
    }

    public void deactivate(EmployeePrincipal admin, String code, UUID employeeId) {
        setStatus(admin, code, employeeId, EmployeeStatus.DISABLED, AuditAction.EMPLOYEE_DEACTIVATED);
    }

    public void activate(EmployeePrincipal admin, String code, UUID employeeId) {
        setStatus(admin, code, employeeId, EmployeeStatus.ACTIVE, AuditAction.EMPLOYEE_REACTIVATED);
    }

    private void setStatus(EmployeePrincipal admin, String code, UUID employeeId, EmployeeStatus status,
                           AuditAction action) {
        stepUp.requireFreshCode(admin, code);
        tx.executeWithoutResult(transaction -> {
            BankEmployee employee = findManagedEmployee(employeeId);
            if (employee.getStatus() != status) {
                employee.setStatus(status);
                invalidateSessions(employee);
                employees.saveAndFlush(employee);
                audit.record(AuditActor.employee(admin.id().toString()), action, employeeId.toString());
            }
        });
    }

    public TemporaryPasswordResponse resetPassword(EmployeePrincipal admin, String code, UUID employeeId) {
        stepUp.requireFreshCode(admin, code);
        return tx.execute(status -> {
            BankEmployee employee = findManagedEmployee(employeeId);
            String temporaryPassword = newTemporaryPassword(employee.getEmail(), employee.getPasswordHash());
            employee.setPasswordHash(hasher.hash(temporaryPassword));
            employee.setMustChangePassword(true);
            invalidateSessions(employee);
            employee.setFailedLoginAttempts(0);
            employee.setLockedUntil(null);
            employees.saveAndFlush(employee);
            audit.record(AuditActor.employee(admin.id().toString()), AuditAction.EMPLOYEE_PASSWORD_RESET,
                    employeeId.toString());
            return new TemporaryPasswordResponse(temporaryPassword);
        });
    }

    public void resetMfa(EmployeePrincipal admin, String code, UUID employeeId) {
        stepUp.requireFreshCode(admin, code);
        tx.executeWithoutResult(transaction -> {
            BankEmployee employee = findManagedEmployee(employeeId);
            employee.setTotpSecretCiphertext(null);
            employee.setMfaEnabled(false);
            employee.setLastTotpStep(null);
            employee.setMfaFailedAttempts(0);
            invalidateSessions(employee);
            employees.saveAndFlush(employee);
            audit.record(AuditActor.employee(admin.id().toString()), AuditAction.EMPLOYEE_MFA_RESET,
                    employeeId.toString());
        });
    }

    private BankEmployee findManagedEmployee(UUID id) {
        BankEmployee employee = employees.findById(id)
                .orElseThrow(() -> new NotFoundException("Employee not found"));
        if (employee.getRole() != EmployeeRole.EMPLOYEE) {
            throw new NotFoundException("Employee not found");
        }
        return employee;
    }

    private String newTemporaryPassword(String email, String currentPasswordHash) {
        for (int attempt = 0; attempt < PASSWORD_GENERATION_ATTEMPTS; attempt++) {
            String candidate = passwords.generate();
            if (passwordPolicy.isValid(candidate, email)
                    && (currentPasswordHash == null || !hasher.matches(candidate, currentPasswordHash))) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to generate a password that satisfies the password policy");
    }

    private void invalidateSessions(BankEmployee employee) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Instant previous = employee.getPasswordChangedAt();
        if (previous != null && !now.isAfter(previous)) {
            now = previous.plusMillis(1);
        }
        employee.setPasswordChangedAt(now);
    }

    private static EmployeeAdminView view(BankEmployee employee) {
        return new EmployeeAdminView(employee.getId(), employee.getEmail(), employee.getFullName(),
                employee.getRole().name(), employee.getStatus().name(), employee.isMfaEnabled(),
                employee.isMustChangePassword(), employee.getCreatedAt(), employee.getLastLoginAt());
    }
}