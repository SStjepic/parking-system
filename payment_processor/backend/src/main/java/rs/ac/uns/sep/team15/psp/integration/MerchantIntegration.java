package rs.ac.uns.sep.team15.psp.integration;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "merchant_integrations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MerchantIntegration {

    @Id
    @Column(name = "merchant_id")
    private UUID merchantId;

    @Column(name = "api_key_hash", unique = true, length = 64)
    private String apiKeyHash;

    @Column(name = "api_key_hint", length = 64)
    private String apiKeyHint;

    @Column(name = "api_key_created_at")
    private Instant apiKeyCreatedAt;

    @Column(name = "api_key_last_used_at")
    private Instant apiKeyLastUsedAt;

    @Column(name = "webhook_secret_enc", length = 512)
    private String webhookSecretEnc;

    @Column(name = "webhook_secret_hint", length = 64)
    private String webhookSecretHint;

    @Column(name = "webhook_secret_created_at")
    private Instant webhookSecretCreatedAt;

    @Column(name = "success_url", length = 2048)
    private String successUrl;

    @Column(name = "failed_url", length = 2048)
    private String failedUrl;

    @Column(name = "error_url", length = 2048)
    private String errorUrl;

    @Column(name = "webhook_url", length = 2048)
    private String webhookUrl;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public MerchantIntegration(UUID merchantId, Instant now) {
        this.merchantId = merchantId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public boolean hasApiKey() {
        return apiKeyHash != null;
    }

    public boolean hasWebhookSecret() {
        return webhookSecretEnc != null;
    }

    public void rotateApiKey(String hash, String hint, Instant now) {
        this.apiKeyHash = hash;
        this.apiKeyHint = hint;
        this.apiKeyCreatedAt = now;
        this.apiKeyLastUsedAt = null;
        this.updatedAt = now;
    }

    public void rotateWebhookSecret(String encryptedSecret, String hint, Instant now) {
        this.webhookSecretEnc = encryptedSecret;
        this.webhookSecretHint = hint;
        this.webhookSecretCreatedAt = now;
        this.updatedAt = now;
    }

    public void updateUrls(String successUrl, String failedUrl, String errorUrl,
                           String webhookUrl, Instant now) {
        this.successUrl = successUrl;
        this.failedUrl = failedUrl;
        this.errorUrl = errorUrl;
        this.webhookUrl = webhookUrl;
        this.updatedAt = now;
    }
}
