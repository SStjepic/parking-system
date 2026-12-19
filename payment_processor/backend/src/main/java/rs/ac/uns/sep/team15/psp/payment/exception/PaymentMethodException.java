package rs.ac.uns.sep.team15.psp.payment.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;

@Getter
public class PaymentMethodException extends RuntimeException {
    private final HttpStatus status;
    private final String errorCode;

    public PaymentMethodException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public static PaymentMethodException notFound(PaymentMethodCode c) {
        return new PaymentMethodException(HttpStatus.NOT_FOUND, "METHOD_NOT_FOUND", "Metoda ne postoji: " + c);
    }
    public static PaymentMethodException notConfigured(PaymentMethodCode c) {
        return new PaymentMethodException(HttpStatus.CONFLICT, "METHOD_NOT_CONFIGURED",
                "Metoda nije podešena: " + c);
    }
    public static PaymentMethodException disabled(PaymentMethodCode c) {
        return new PaymentMethodException(HttpStatus.CONFLICT, "METHOD_DISABLED",
                "Metoda trenutno nije dostupna: " + c);
    }
    public static PaymentMethodException lastActive() {
        return new PaymentMethodException(HttpStatus.CONFLICT, "LAST_ACTIVE_METHOD",
                "Mora ostati bar jedna aktivna metoda plaćanja.");
    }
}
