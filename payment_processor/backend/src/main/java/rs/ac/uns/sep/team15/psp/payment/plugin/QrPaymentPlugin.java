package rs.ac.uns.sep.team15.psp.payment.plugin;


import org.springframework.stereotype.Component;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;

import java.util.List;
import java.util.Map;


@Component
public class QrPaymentPlugin extends AbstractBankPlugin {

    @Override public PaymentMethodCode code() { return PaymentMethodCode.QR; }

    @Override public List<ConfigField> fields() {
        return List.of(
                new ConfigField("accountNumber", "Broj računa primaoca", "text", true, 22),
                new ConfigField("receiverName", "Naziv primaoca", "text", true, 70));
    }

    @Override public Map<String, String> validateAndNormalize(Map<String, String> raw) {
        return validateFields(raw);
    }
}