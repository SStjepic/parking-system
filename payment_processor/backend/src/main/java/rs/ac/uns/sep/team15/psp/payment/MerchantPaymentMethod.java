package rs.ac.uns.sep.team15.psp.payment;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "merchant_payment_methods")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MerchantPaymentMethod {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Column(name = "method_id", nullable = false)
    private UUID methodId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MerchantMethodStatus status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "config_public", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> configPublic;

    @Column(name = "config_secret_enc")
    private String configSecretEnc;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;

    public MerchantPaymentMethod(UUID merchantId, UUID methodId, Map<String, String> config,
                                 UUID userId, Instant now) {
        this(merchantId, methodId, config, null, userId, now);
    }

    public MerchantPaymentMethod(UUID merchantId, UUID methodId, Map<String, String> config,
                                 String encryptedSecrets, UUID userId, Instant now) {
        this.merchantId = merchantId;
        this.methodId = methodId;
        this.status = MerchantMethodStatus.INACTIVE;
        this.configPublic = config;
        this.configSecretEnc = encryptedSecrets;
        this.createdAt = now;
        this.updatedAt = now;
        this.updatedBy = userId;
    }

    public boolean isActive() { return status == MerchantMethodStatus.ACTIVE; }

    public void updateConfig(Map<String, String> config, String encryptedSecrets, UUID userId, Instant now) {
        this.configPublic = config;
        this.configSecretEnc = encryptedSecrets;
        touch(userId, now);
    }

    public void activate(UUID userId, Instant now) {
        this.status = MerchantMethodStatus.ACTIVE;
        touch(userId, now);
    }

    public void deactivate(UUID userId, Instant now) {
        this.status = MerchantMethodStatus.INACTIVE;
        touch(userId, now);
    }

    private void touch(UUID userId, Instant now) {
        this.updatedBy = userId;
        this.updatedAt = now;
    }
}
