package rs.ac.uns.sep.team15.psp.payment.plugin;

import org.springframework.stereotype.Component;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.payment.exception.PaymentMethodException;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class PaymentPluginRegistry {

    private final Map<PaymentMethodCode, PaymentMethodPlugin> plugins;

    public PaymentPluginRegistry(List<PaymentMethodPlugin> all) {
        this.plugins = all.stream().collect(Collectors.toUnmodifiableMap(
                PaymentMethodPlugin::code, Function.identity()));
    }

    public PaymentMethodPlugin get(PaymentMethodCode code) {
        PaymentMethodPlugin p = plugins.get(code);
        if (p == null) throw PaymentMethodException.notFound(code);
        return p;
    }
}
