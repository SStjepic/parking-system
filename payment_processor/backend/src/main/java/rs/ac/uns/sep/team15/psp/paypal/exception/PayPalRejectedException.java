package rs.ac.uns.sep.team15.psp.paypal.exception;

public class PayPalRejectedException extends RuntimeException {

    public PayPalRejectedException(String message) {
        super(message);
    }
}
