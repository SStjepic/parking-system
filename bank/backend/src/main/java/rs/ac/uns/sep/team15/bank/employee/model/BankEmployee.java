package rs.ac.uns.sep.team15.bank.employee.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import rs.ac.uns.sep.team15.bank.customer.model.IdentificationDocumentType;

@Entity
@Table(name = "bank_employee")
@Getter @Setter @NoArgsConstructor
public class BankEmployee {

    public static final String ADMIN_KEY = "ADMIN";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "first_name", length = 100)
    private String firstName;

    @Column(name = "last_name", length = 100)
    private String lastName;

    @Column(name = "jmbg_ciphertext", length = 512)
    private String jmbgCiphertext;

    @Column(name = "jmbg_hash", length = 64)
    private String jmbgHash;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(length = 100)
    private String nationality;

    @Column(length = 100)
    private String country;

    @Column(length = 100)
    private String city;

    @Column(length = 150)
    private String street;

    @Column(name = "street_number", length = 32)
    private String streetNumber;

    @Column(name = "postal_code", length = 20)
    private String postalCode;

    @Column(name = "phone_number", length = 30)
    private String phoneNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "identification_document_type", length = 24)
    private IdentificationDocumentType identificationDocumentType;

    @Column(name = "identification_document_number_ciphertext", length = 512)
    private String identificationDocumentNumberCiphertext;

    @Column(name = "identification_document_expiry_date")
    private LocalDate identificationDocumentExpiryDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private EmployeeRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private EmployeeStatus status = EmployeeStatus.ACTIVE;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword = true;

    @Column(name = "password_changed_at")
    private Instant passwordChangedAt;

    @Column(name = "totp_secret_ciphertext", length = 512)
    private String totpSecretCiphertext;

    @Column(name = "mfa_enabled", nullable = false)
    private boolean mfaEnabled;

    @Column(name = "last_totp_step")
    private Long lastTotpStep;

    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts;

    @Column(name = "mfa_failed_attempts", nullable = false)
    private int mfaFailedAttempts;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "single_admin_key", length = 5)
    private String singleAdminKey;

    @Column(name = "created_by", nullable = false, length = 128)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Version
    private long version;

    public void setEmail(String email) {
        this.email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    public void setRole(EmployeeRole role) {
        this.role = role;
        this.singleAdminKey = role == EmployeeRole.ADMIN ? ADMIN_KEY : null;
    }
}