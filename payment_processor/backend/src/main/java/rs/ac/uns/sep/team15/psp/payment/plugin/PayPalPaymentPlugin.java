package rs.ac.uns.sep.team15.psp.payment.plugin;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.payment.exception.InvalidPaymentConfigException;

@Component
public class PayPalPaymentPlugin implements PaymentMethodPlugin {

    private static final Set<String> SECRET_FIELDS = Set.of("clientSecret");
    private static final int CLIENT_ID_MAX_LENGTH = 255;
    private static final int CLIENT_SECRET_MAX_LENGTH = 512;

    @Override
    public PaymentMethodCode code() {
        return PaymentMethodCode.PAYPAL;
    }

    @Override
    public List<ConfigField> fields() {
        return List.of(
                new ConfigField("clientId", "PayPal client ID", "text", true, CLIENT_ID_MAX_LENGTH),
                new ConfigField("clientSecret", "PayPal client secret", "password", true, CLIENT_SECRET_MAX_LENGTH));
    }

    @Override
    public Set<String> secretFields() {
        return SECRET_FIELDS;
    }

    @Override
    public Map<String, String> validateAndNormalize(Map<String, String> raw) {
        Map<String, String> errors = new LinkedHashMap<>();
        Map<String, String> input = raw == null ? Map.of() : raw;
        Map<String, String> clean = new LinkedHashMap<>();
        Set<String> allowed = Set.of("clientId", "clientSecret");

        input.keySet().stream().filter(name -> !allowed.contains(name))
                .forEach(name -> errors.put(name, "Unknown field"));
        validateField(input, "clientId", CLIENT_ID_MAX_LENGTH, errors, clean);
        validateField(input, "clientSecret", CLIENT_SECRET_MAX_LENGTH, errors, clean);

        if (!errors.isEmpty()) {
            throw new InvalidPaymentConfigException(errors);
        }
        return clean;
    }

    private static void validateField(Map<String, String> input, String name, int maxLength,
                                      Map<String, String> errors, Map<String, String> clean) {
        String value = input.get(name) == null ? "" : input.get(name).trim();
        if (value.isEmpty()) {
            errors.put(name, "This field is required");
        } else if (value.length() > maxLength) {
            errors.put(name, "Maximum length is " + maxLength);
        } else {
            clean.put(name, value);
        }
    }
}
