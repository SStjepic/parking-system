package rs.ac.uns.sep.team15.psp.payment;

import java.util.List;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.payment.plugin.PaymentMethodPlugin;

@Component
@RequiredArgsConstructor
public class PaymentMethodCatalogRegistrar implements ApplicationRunner {

    private final List<PaymentMethodPlugin> plugins;
    private final PaymentMethodRepository methods;

    @Override
    public void run(ApplicationArguments args) {
        for (PaymentMethodPlugin plugin : plugins) {
            if (methods.findByCode(plugin.code()).isPresent()) {
                continue;
            }
            try {
                methods.save(PaymentMethod.register(plugin.code(), plugin.displayName()));
            } catch (DataIntegrityViolationException exception) {
                if (methods.findByCode(plugin.code()).isEmpty()) {
                    throw exception;
                }
            }
        }
    }
}
