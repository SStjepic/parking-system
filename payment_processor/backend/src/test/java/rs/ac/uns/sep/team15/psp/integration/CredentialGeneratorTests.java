package rs.ac.uns.sep.team15.psp.integration;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CredentialGeneratorTests {

    @Test
    void generatesPrefixedUrlSafeCredentialsAndRedactedHints() {
        CredentialGenerator generator = new CredentialGenerator();

        String apiKey = generator.generateApiKey();
        String webhookSecret = generator.generateWebhookSecret();

        assertThat(apiKey).matches("psp_sk_[A-Za-z0-9_-]{43}");
        assertThat(webhookSecret).matches("psp_whsec_[A-Za-z0-9_-]{43}");
        assertThat(generator.sha256Hex(apiKey)).matches("[0-9a-f]{64}");
        assertThat(generator.hint(apiKey, CredentialGenerator.API_KEY_PREFIX))
                .isEqualTo(CredentialGenerator.API_KEY_PREFIX + "••••••••"
                        + apiKey.substring(apiKey.length() - 4));
    }
}