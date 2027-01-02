package rs.ac.uns.sep.team15.psp.payment.plugin;


import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;

import java.util.List;
import java.util.Map;
import java.util.Set;

public interface PaymentMethodPlugin {
    PaymentMethodCode code();

    List<ConfigField> fields();

    Map<String, String> validateAndNormalize(Map<String, String> raw);

    default Set<String> secretFields() {
        return Set.of();
    }
}