package rs.ac.uns.sep.team15.psp.integration;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import rs.ac.uns.sep.team15.psp.email.SecretCipher;
import rs.ac.uns.sep.team15.psp.integration.dto.IntegrationResponse;
import rs.ac.uns.sep.team15.psp.integration.dto.UpdateUrlsRequest;
import rs.ac.uns.sep.team15.psp.merchant.Merchant;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MerchantIntegrationServiceTests {

    private static final Instant NOW = Instant.parse("2026-02-01T12:00:00Z");
    private static final String EMAIL = "merchant@example.com";
    private static final String PSP_URL = "https://psp.example";

    @Test
    void returnsEmptyIntegrationForMerchantWithoutSavedSettings() {
        Fixture fixture = new Fixture();
        when(fixture.integrations.findById(fixture.merchantId)).thenReturn(Optional.empty());

        IntegrationResponse response = fixture.service.getView(" Merchant@Example.com ");

        assertThat(response.merchantId()).isEqualTo(fixture.merchantId);
        assertThat(response.pspBaseUrl()).isEqualTo(PSP_URL);
        assertThat(response.apiKey().generated()).isFalse();
        assertThat(response.webhookSecret().generated()).isFalse();
        assertThat(response.urls().successUrl()).isNull();
        verify(fixture.users).findByEmail(EMAIL);
    }

    @Test
    void validatesAndPersistsMerchantUrls() {
        Fixture fixture = new Fixture();
        MerchantIntegration integration = new MerchantIntegration(fixture.merchantId, NOW.minusSeconds(60));
        when(fixture.merchants.findByIdForUpdate(fixture.merchantId))
                .thenReturn(Optional.of(new Merchant("Merchant", EMAIL, UUID.randomUUID(), NOW, "123456789")));
        when(fixture.integrations.findById(fixture.merchantId)).thenReturn(Optional.of(integration));

        IntegrationResponse response = fixture.service.updateUrls(EMAIL, new UpdateUrlsRequest(
                " https://merchant.example/success ", "https://merchant.example/failed",
                "https://merchant.example/error", "https://merchant.example/webhook"));

        assertThat(response.urls().successUrl()).isEqualTo("https://merchant.example/success");
        assertThat(response.urls().failedUrl()).isEqualTo("https://merchant.example/failed");
        assertThat(response.urls().webhookUrl()).isEqualTo("https://merchant.example/webhook");
        assertThat(integration.getUpdatedAt()).isEqualTo(NOW);
        verify(fixture.integrations).save(integration);
    }

    @Test
    void rotatesApiKeyAndEncryptedWebhookSecret() {
        Fixture fixture = new Fixture();
        MerchantIntegration integration = new MerchantIntegration(fixture.merchantId, NOW.minusSeconds(60));
        when(fixture.merchants.findByIdForUpdate(fixture.merchantId))
                .thenReturn(Optional.of(new Merchant("Merchant", EMAIL, UUID.randomUUID(), NOW, "123456789")));
        when(fixture.integrations.findById(fixture.merchantId)).thenAnswer(invocation -> Optional.of(integration));

        var apiKey = fixture.service.regenerateApiKey(EMAIL);
        var webhookSecret = fixture.service.regenerateWebhookSecret(EMAIL);

        assertThat(apiKey.apiKey()).matches("psp_sk_[A-Za-z0-9_-]{43}");
        assertThat(apiKey.createdAt()).isEqualTo(NOW);
        assertThat(integration.getApiKeyHash()).isEqualTo(fixture.generator.sha256Hex(apiKey.apiKey()));
        assertThat(integration.getApiKeyHint()).isEqualTo(
                fixture.generator.hint(apiKey.apiKey(), CredentialGenerator.API_KEY_PREFIX));
        assertThat(webhookSecret.webhookSecret()).matches("psp_whsec_[A-Za-z0-9_-]{43}");
        assertThat(fixture.cipher.decrypt(integration.getWebhookSecretEnc())).isEqualTo(webhookSecret.webhookSecret());
        assertThat(integration.getWebhookSecretHint()).isEqualTo(
                fixture.generator.hint(webhookSecret.webhookSecret(), CredentialGenerator.WEBHOOK_SECRET_PREFIX));
        verify(fixture.integrations, org.mockito.Mockito.times(2)).save(integration);
    }

    @Test
    void deniesNonMerchantUsersBeforeLoadingMerchantSettings() {
        Fixture fixture = new Fixture();
        PspUser admin = new PspUser(EMAIL, "hash", rs.ac.uns.sep.team15.psp.user.PspRole.SUPER_ADMIN, NOW);
        when(fixture.users.findByEmail(EMAIL)).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> fixture.service.getView(EMAIL)).isInstanceOf(AccessDeniedException.class);

        verify(fixture.integrations, never()).findById(any());
    }

    private static final class Fixture {
        private final UUID merchantId = UUID.randomUUID();
        private final MerchantIntegrationRepository integrations = mock(MerchantIntegrationRepository.class);
        private final MerchantRepository merchants = mock(MerchantRepository.class);
        private final PspUserRepository users = mock(PspUserRepository.class);
        private final CredentialGenerator generator = new CredentialGenerator();
        private final SecretCipher cipher = new SecretCipher(Base64.getEncoder().encodeToString(new byte[32]));
        private final MerchantIntegrationService service = createService();

        private Fixture() {
            PspUser user = PspUser.newMerchantUser(EMAIL, "hash", merchantId, NOW, NOW.plusSeconds(60));
            when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        }

        private MerchantIntegrationService createService() {
            MerchantIntegrationService service = new MerchantIntegrationService(integrations, merchants, users,
                    generator, new IntegrationUrlValidator(), cipher, Clock.fixed(NOW, ZoneOffset.UTC));
            ReflectionTestUtils.setField(service, "pspBaseUrl", PSP_URL);
            return service;
        }
    }
}