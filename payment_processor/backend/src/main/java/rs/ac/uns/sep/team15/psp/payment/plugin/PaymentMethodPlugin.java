package rs.ac.uns.sep.team15.psp.payment.plugin;


import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;

import java.util.List;
import java.util.Map;

public interface PaymentMethodPlugin {
    PaymentMethodCode code();

    List<ConfigField> fields();

    Map<String, String> validateAndNormalize(Map<String, String> raw);
}