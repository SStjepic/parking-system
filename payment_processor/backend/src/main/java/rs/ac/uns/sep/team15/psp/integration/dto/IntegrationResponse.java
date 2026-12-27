package rs.ac.uns.sep.team15.psp.integration.dto;

import rs.ac.uns.sep.team15.psp.integration.MerchantIntegration;

import java.util.UUID;

public record IntegrationResponse(UUID merchantId, String pspBaseUrl,
                              CredentialInfo apiKey, CredentialInfo webhookSecret,
                              UrlsResponse urls) {

    public static IntegrationResponse of(MerchantIntegration i, String pspBaseUrl) {
        return new IntegrationResponse(
                i.getMerchantId(),
                pspBaseUrl,
                new CredentialInfo(i.hasApiKey(), i.getApiKeyHint(),
                        i.getApiKeyCreatedAt(), i.getApiKeyLastUsedAt()),
                new CredentialInfo(i.hasWebhookSecret(), i.getWebhookSecretHint(),
                        i.getWebhookSecretCreatedAt(), null),
                new UrlsResponse(i.getSuccessUrl(), i.getFailedUrl(), i.getErrorUrl(), i.getWebhookUrl()));
    }

    public static IntegrationResponse empty(UUID merchantId, String pspBaseUrl) {
        return new IntegrationResponse(merchantId, pspBaseUrl,
                new CredentialInfo(false, null, null, null),
                new CredentialInfo(false, null, null, null),
                new UrlsResponse(null, null, null, null));
    }
}