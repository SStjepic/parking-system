package rs.ac.uns.sep.team15.psp.webhook.client;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.common.security.HmacSigner;
import rs.ac.uns.sep.team15.psp.email.SecretCipher;
import rs.ac.uns.sep.team15.psp.integration.MerchantIntegration;
import rs.ac.uns.sep.team15.psp.integration.MerchantIntegrationRepository;
import rs.ac.uns.sep.team15.psp.webhook.dto.WebhookJob;

/**
 * PSP -> merchant: one signed delivery attempt (PSP -> merchant webhook contract).
 * Signed string: timestamp + "\nPOST\n" + raw path and query of the webhook URL + "\n" + exact body.
 * The HMAC key is the full webhook secret string, prefix included.
 */
@Component
@Slf4j
public class MerchantWebhookClient {

    private final RestClient restClient;
    private final MerchantIntegrationRepository integrationRepository;
    private final SecretCipher secretCipher;
    private final HmacSigner signer;
    private final Clock clock;

    public MerchantWebhookClient(@Qualifier("webhookRestClient") RestClient restClient,
                                MerchantIntegrationRepository integrationRepository,
                                SecretCipher secretCipher, HmacSigner signer, Clock clock) {
        this.restClient = restClient;
        this.integrationRepository = integrationRepository;
        this.secretCipher = secretCipher;
        this.signer = signer;
        this.clock = clock;
    }

    public DeliveryResult send(WebhookJob job) {
        Optional<MerchantIntegration> integration = integrationRepository.findById(job.merchantId());
        if (integration.isEmpty() || !integration.get().hasWebhookSecret()
                || isBlank(integration.get().getWebhookUrl())) {
            // Not a permanent error: the merchant may finish its setup before the retries run out.
            return DeliveryResult.failed(null, "Webhook URL or secret is not configured");
        }

        URI uri;
        try {
            uri = URI.create(integration.get().getWebhookUrl());
        } catch (IllegalArgumentException e) {
            return DeliveryResult.failed(null, "Webhook URL is invalid");
        }

        // Read the current secret on every attempt, so a rotation applies to retries too.
        String secret = secretCipher.decrypt(integration.get().getWebhookSecretEnc());
        byte[] body = job.payload().getBytes(StandardCharsets.UTF_8);
        // Fresh timestamp and signature for every attempt; never the event's own time.
        String timestamp = String.valueOf(clock.instant().getEpochSecond());
        String signature = signer.sign(secret, timestamp, "POST", rawPathAndQuery(uri), body);

        try {
            int status = restClient.post()
                    .uri(uri)
                    .headers(h -> {
                        h.set("X-Event-Id", job.eventId().toString());
                        h.set("X-Timestamp", timestamp);
                        h.set("X-Signature", signature);
                    })
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .exchange((req, res) -> res.getStatusCode().value());

            if (status >= 200 && status < 300) {
                return DeliveryResult.ok(status);
            }
            return DeliveryResult.failed(status, "Merchant answered HTTP " + status);
        } catch (ResourceAccessException e) {
            return DeliveryResult.failed(null, "Merchant endpoint unreachable or timed out");
        } catch (RestClientException e) {
            return DeliveryResult.failed(null, "Merchant request failed");
        }
        // Neither the secret, the signature, the URL nor the body is ever logged.
    }

    /** As it appears on the request line, which is what the merchant verifies. */
    private String rawPathAndQuery(URI uri) {
        String path = isBlank(uri.getRawPath()) ? "/" : uri.getRawPath();
        return uri.getRawQuery() == null ? path : path + "?" + uri.getRawQuery();
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}