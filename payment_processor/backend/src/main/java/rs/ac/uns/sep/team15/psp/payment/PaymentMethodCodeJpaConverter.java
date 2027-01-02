package rs.ac.uns.sep.team15.psp.payment;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class PaymentMethodCodeJpaConverter implements AttributeConverter<PaymentMethodCode, String> {

    @Override
    public String convertToDatabaseColumn(PaymentMethodCode attribute) {
        return attribute == null ? null : attribute.value();
    }

    @Override
    public PaymentMethodCode convertToEntityAttribute(String dbData) {
        return dbData == null ? null : PaymentMethodCode.of(dbData);
    }
}
