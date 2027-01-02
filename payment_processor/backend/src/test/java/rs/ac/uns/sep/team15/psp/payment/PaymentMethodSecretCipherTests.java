package rs.ac.uns.sep.team15.psp.payment;

import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class PaymentMethodSecretCipherTests {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void encryptsSecretConfigurationAndKeepsEmptyConfigurationsKeyless() {
        PaymentMethodSecretCipher cipher = new PaymentMethodSecretCipher(KEY, JsonMapper.builder().build());
        Map<String, String> secrets = Map.of("clientSecret", "merchant-secret");

        String encrypted = cipher.encrypt(secrets);

        assertThat(encrypted).doesNotContain("merchant-secret");
        assertThat(cipher.decrypt(encrypted)).isEqualTo(secrets);
        assertThat(cipher.encrypt(Map.of())).isNull();
    }

    @Test
    void requiresASeparateKeyOnlyWhenPaymentMethodSecretsAreUsed() {
        PaymentMethodSecretCipher cipher = new PaymentMethodSecretCipher("", JsonMapper.builder().build());

        assertThat(cipher.decrypt(null)).isEmpty();
        assertThatIllegalStateException()
                .isThrownBy(() -> cipher.encrypt(Map.of("clientSecret", "merchant-secret")))
                .withMessageContaining("PSP_PAYMENT_METHOD_CONFIG_KEY");
    }
}
