package rs.ac.uns.sep.team15.psp.payment.plugin;

import java.util.Map;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.payment.exception.InvalidPaymentConfigException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PayPalPaymentPluginTests {

    private final PayPalPaymentPlugin plugin = new PayPalPaymentPlugin();

    @Test
    void validatesMerchantCredentialsAndMarksOnlyTheClientSecretAsSecret() {
        Map<String, String> normalized = plugin.validateAndNormalize(Map.of(
                "clientId", " merchant-client ",
                "clientSecret", " merchant-secret "));

        assertThat(plugin.code()).isEqualTo(PaymentMethodCode.PAYPAL);
        assertThat(normalized).containsEntry("clientId", "merchant-client")
                .containsEntry("clientSecret", "merchant-secret");
        assertThat(plugin.secretFields()).containsExactly("clientSecret");
        assertThat(plugin.fields()).filteredOn(field -> field.name().equals("clientSecret"))
                .singleElement().extracting(ConfigField::type).isEqualTo("password");
    }

    @Test
    void rejectsMissingSecretsAndUnknownConfigurationFields() {
        assertThatThrownBy(() -> plugin.validateAndNormalize(Map.of("clientId", "merchant-client")))
                .isInstanceOf(InvalidPaymentConfigException.class);
        assertThatThrownBy(() -> plugin.validateAndNormalize(Map.of(
                "clientId", "merchant-client",
                "clientSecret", "merchant-secret",
                "webhookUrl", "https://attacker.example")))
                .isInstanceOf(InvalidPaymentConfigException.class);
    }
}
