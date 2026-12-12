package rs.ac.uns.sep.team15.psp.user;

import java.time.Duration;
import java.time.Instant;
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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "psp_users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PspUser {

    static final int MAX_FAILED_LOGIN_ATTEMPTS = 10;
    static final Duration LOCK_DURATION = Duration.ofMinutes(30);

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private PspRole role;

    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "merchant_id")
    private UUID merchantId;

    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword;

    @Column(name = "temp_password_expires_at")
    private Instant tempPasswordExpiresAt;

    @Column(name = "password_changed_at")
    private Instant passwordChangedAt;

    public static PspUser newMerchantUser(String email, String tempPasswordHash,
                                          UUID merchantId, Instant now, Instant tempPasswordExpiresAt) {
        PspUser u = new PspUser(email, tempPasswordHash, PspRole.MERCHANT, now);
        u.merchantId = merchantId;
        u.mustChangePassword = true;
        u.tempPasswordExpiresAt = tempPasswordExpiresAt;
        return u;
    }

    public void changePassword(String newHash, Instant now) {
        this.passwordHash = newHash;
        this.mustChangePassword = false;
        this.tempPasswordExpiresAt = null;
        this.passwordChangedAt = now;
    }

    public PspUser(String email, String passwordHash, PspRole role, Instant createdAt) {
        this.email = normalizeEmail(email);
        this.passwordHash = passwordHash;
        this.role = role;
        this.createdAt = createdAt;
    }

    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    public boolean isTemporaryPasswordExpired(Instant now) {
        return mustChangePassword && (tempPasswordExpiresAt == null || !now.isBefore(tempPasswordExpiresAt));
    }

    public boolean recordFailedLogin(Instant now) {
        if (isLocked(now)) {
            return false;
        }
        failedLoginAttempts++;
        if (failedLoginAttempts < MAX_FAILED_LOGIN_ATTEMPTS) {
            return false;
        }
        failedLoginAttempts = 0;
        lockedUntil = now.plus(LOCK_DURATION);
        return true;
    }

    public void recordSuccessfulLogin() {
        failedLoginAttempts = 0;
        lockedUntil = null;
    }
}
