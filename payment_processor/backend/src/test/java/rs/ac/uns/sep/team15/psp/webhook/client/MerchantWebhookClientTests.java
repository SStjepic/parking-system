package rs.ac.uns.sep.team15.psp.webhook.client;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import rs.ac.uns.sep.team15.psp.common.security.HmacSigner;
import rs.ac.uns.sep.team15.psp.webhook.dto.WebhookJob;
import rs.ac.uns.sep.team15.psp.email.SecretCipher;
import rs.ac.uns.sep.team15.psp.integration.MerchantIntegration;
import rs.ac.uns.sep.team15.psp.integration.MerchantIntegrationRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.http.HttpMethod.POST;

class MerchantWebhookClientTests {

    private static final Instant NOW = Instant.parse("2027-01-18T16:30:00Z");
    private static final UUID MERCHANT_ID = UUID.randomUUID();
    private static final UUID EVENT_ID = UUID.randomUUID();
    private static final String SECRET = "psp_whsec_test-webhook-secret";
    private static final String PAYLOAD = "{\"eventId\":\"" + EVENT_ID + "\",\"type\":\"REFUND\","
            + "\"status\":\"REFUNDED\"}";
    private static final URI WEBHOOK_URI = URI.create("http://parking.example/api/payments/webhook?tenant=a");

    @Test
    void signsAndDeliversExactRefundPayloadBytes() {
        MerchantIntegrationRepository integrations = mock(MerchantIntegrationRepository.class);
        MerchantIntegration integration = mock(MerchantIntegration.class);
        when(integrations.findById(MERCHANT_ID)).thenReturn(Optional.of(integration));
        when(integration.hasWebhookSecret()).thenReturn(true);
        when(integration.getWebhookUrl()).thenReturn(WEBHOOK_URI.toString());
        when(integration.getWebhookSecretEnc()).thenReturn("ciphertext");
        SecretCipher cipher = mock(SecretCipher.class);
        when(cipher.decrypt("ciphertext")).thenReturn(SECRET);

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        HmacSigner signer = new HmacSigner();
        MerchantWebhookClient client = new MerchantWebhookClient(builder.build(), integrations, cipher, signer,
                Clock.fixed(NOW, ZoneOffset.UTC));
        String timestamp = String.valueOf(NOW.getEpochSecond());
        byte[] body = PAYLOAD.getBytes(StandardCharsets.UTF_8);
        String signature = signer.sign(SECRET, timestamp, "POST", "/api/payments/webhook?tenant=a", body);
        server.expect(requestTo(WEBHOOK_URI))
                .andExpect(method(POST))
                .andExpect(header("X-Event-Id", EVENT_ID.toString()))
                .andExpect(header("X-Timestamp", timestamp))
                .andExpect(header("X-Signature", signature))
                .andExpect(content().bytes(body))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andRespond(withSuccess());

        DeliveryResult result = client.send(new WebhookJob(EVENT_ID, MERCHANT_ID, PAYLOAD));

        assertThat(result.delivered()).isTrue();
        assertThat(result.httpStatus()).isEqualTo(200);
        server.verify();
    }
}