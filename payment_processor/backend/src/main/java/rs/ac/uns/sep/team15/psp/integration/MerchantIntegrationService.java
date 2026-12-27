package rs.ac.uns.sep.team15.psp.integration;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.email.SecretCipher;
import rs.ac.uns.sep.team15.psp.integration.dto.*;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;

@Service
@RequiredArgsConstructor
@Slf4j
public class MerchantIntegrationService {

    private final MerchantIntegrationRepository integrationRepository;
    private final MerchantRepository merchantRepository;
    private final PspUserRepository userRepository;
    private final CredentialGenerator credentialGenerator;
    private final IntegrationUrlValidator urlValidator;
    private final SecretCipher secretCipher;
    private final Clock clock;

    @Value("${psp.public-base-url}")
    private String pspBaseUrl;

    @Transactional(readOnly = true)
    public IntegrationResponse getView(String userEmail) {
        UUID merchantId = currentMerchantUser(userEmail).getMerchantId();
        return integrationRepository.findById(merchantId)
                .map(i -> IntegrationResponse.of(i, pspBaseUrl))
                .orElseGet(() -> IntegrationResponse.empty(merchantId, pspBaseUrl));
    }

    @Transactional
    public IntegrationResponse updateUrls(String userEmail, UpdateUrlsRequest request) {
        PspUser user = currentMerchantUser(userEmail);
        UrlsResponse urls = urlValidator.validate(request);

        MerchantIntegration integration = lockAndLoad(user.getMerchantId());
        integration.updateUrls(urls.successUrl(), urls.failedUrl(), urls.errorUrl(),
                urls.webhookUrl(), clock.instant());
        integrationRepository.save(integration);

        log.info("Integration URLs updated for merchant {} by user {}",
                user.getMerchantId(), user.getId());
        return IntegrationResponse.of(integration, pspBaseUrl);
    }

    /** Can be used for initial generation but also for the updates later on */
    @Transactional
    public GeneratedApiKeyResponse regenerateApiKey(String userEmail) {
        PspUser user = currentMerchantUser(userEmail);
        MerchantIntegration integration = lockAndLoad(user.getMerchantId());

        String apiKey = credentialGenerator.generateApiKey();
        Instant now = clock.instant();
        integration.rotateApiKey(
                credentialGenerator.sha256Hex(apiKey),
                credentialGenerator.hint(apiKey, CredentialGenerator.API_KEY_PREFIX),
                now);
        integrationRepository.save(integration);

        log.info("API key regenerated for merchant {} by user {}", user.getMerchantId(), user.getId());
        return new GeneratedApiKeyResponse(apiKey, now);
    }

    @Transactional
    public GeneratedWebhookSecretResponse regenerateWebhookSecret(String userEmail) {
        PspUser user = currentMerchantUser(userEmail);
        MerchantIntegration integration = lockAndLoad(user.getMerchantId());

        String secret = credentialGenerator.generateWebhookSecret();
        Instant now = clock.instant();
        integration.rotateWebhookSecret(
                secretCipher.encrypt(secret),
                credentialGenerator.hint(secret, CredentialGenerator.WEBHOOK_SECRET_PREFIX),
                now);
        integrationRepository.save(integration);

        log.info("Webhook secret regenerated for merchant {} by user {}",
                user.getMerchantId(), user.getId());
        return new GeneratedWebhookSecretResponse(secret, now);
    }

    private PspUser currentMerchantUser(String email) {
        PspUser user = userRepository.findByEmail(PspUser.normalizeEmail(email))
                .orElseThrow(() -> new AccessDeniedException("Unknown user"));
        if (user.getMerchantId() == null) {
            throw new AccessDeniedException("Not a merchant user");
        }
        return user;
    }

    private MerchantIntegration lockAndLoad(UUID merchantId) {
        merchantRepository.findByIdForUpdate(merchantId)
                .orElseThrow(() -> new AccessDeniedException("Merchant not found"));
        return integrationRepository.findById(merchantId)
                .orElseGet(() -> new MerchantIntegration(merchantId, clock.instant()));
    }
}