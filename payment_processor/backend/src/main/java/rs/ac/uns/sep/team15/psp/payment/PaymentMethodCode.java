package rs.ac.uns.sep.team15.psp.payment;

import java.util.regex.Pattern;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public record PaymentMethodCode(String value) {

    private static final Pattern VALID_CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,15}");

    public static final PaymentMethodCode CARD = new PaymentMethodCode("CARD");
    public static final PaymentMethodCode QR = new PaymentMethodCode("QR");
    public static final PaymentMethodCode PAYPAL = new PaymentMethodCode("PAYPAL");

    public PaymentMethodCode {
        if (value == null || !VALID_CODE.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid payment method code");
        }
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static PaymentMethodCode of(String value) {
        return new PaymentMethodCode(value);
    }

    @JsonValue
    @Override
    public String value() {
        return value;
    }

    @Override
    public String toString() {
        return value;
    }
}
