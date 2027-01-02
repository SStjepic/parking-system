package rs.ac.uns.sep.team15.psp.payment;

import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class PaymentMethodCodeConverter implements Converter<String, PaymentMethodCode> {

    @Override
    public PaymentMethodCode convert(String source) {
        return PaymentMethodCode.of(source);
    }
}
