package rs.ac.uns.sep.team15.psp.paypal.exception;

public class PayPalUnavailableException extends RuntimeException {

    public PayPalUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }

    public PayPalUnavailableException(String message) {
        super(message);
    }
}
