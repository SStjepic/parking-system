package rs.ac.uns.sep.team15.psp.email;

import java.time.Duration;
import java.time.Instant;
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
@Table(name = "merchant_emails")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MerchantEmail {

    private static final Duration MAX_BACKOFF = Duration.ofHours(1);

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private MerchantEmailType type;

    @Column(nullable = false, length = 254)
    private String recipient;

    @Column(name = "merchant_name", nullable = false, length = 150)
    private String merchantName;

    @Column(name = "temp_password_enc", length = 512)
    private String tempPasswordEnc;

    @Column(name = "temp_password_expires_at")
    private Instant tempPasswordExpiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MerchantEmailStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    public static MerchantEmail accountCreated(UUID merchantId, String merchantName, String recipient,
                                               String encryptedPassword, Instant passwordExpiresAt,
                                               Instant now) {
        MerchantEmail email = new MerchantEmail();
        email.merchantId = merchantId;
        email.type = MerchantEmailType.ACCOUNT_CREATED;
        email.merchantName = merchantName;
        email.recipient = recipient;
        email.tempPasswordEnc = encryptedPassword;
        email.tempPasswordExpiresAt = passwordExpiresAt;
        email.status = MerchantEmailStatus.PENDING;
        email.nextAttemptAt = now;
        email.createdAt = now;
        return email;
    }

    public void lease(Instant now, Duration leaseDuration) {
        nextAttemptAt = now.plus(leaseDuration);
    }

    public void markSent(Instant now) {
        if (status != MerchantEmailStatus.PENDING) {
            return;
        }
        status = MerchantEmailStatus.SENT;
        sentAt = now;
        tempPasswordEnc = null;
        lastError = null;
    }

    public void markFailed(Instant now, String error, int maxAttempts) {
        if (status != MerchantEmailStatus.PENDING) {
            return;
        }
        attempts++;
        lastError = error == null ? null : error.substring(0, Math.min(error.length(), 500));
        if (attempts >= maxAttempts) {
            status = MerchantEmailStatus.FAILED;
            tempPasswordEnc = null;
            return;
        }
        Duration backoff = Duration.ofSeconds(30).multipliedBy(1L << Math.min(attempts - 1, 10));
        if (backoff.compareTo(MAX_BACKOFF) > 0) {
            backoff = MAX_BACKOFF;
        }
        nextAttemptAt = now.plus(backoff);
    }
}