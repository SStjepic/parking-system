package rs.ac.uns.sep.team15.psp.payment.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;

import java.util.Map;

@Getter
public class InvalidPaymentConfigException extends PaymentMethodException {
    private final Map<String, String> fieldErrors;

    public InvalidPaymentConfigException(Map<String, String> fieldErrors) {
        super(HttpStatus.BAD_REQUEST, "INVALID_CONFIG", "Konfiguracija nije ispravna.");
        this.fieldErrors = fieldErrors;
    }
}