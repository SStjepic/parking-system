package rs.ac.uns.sep.team15.psp.bank.exception;

/** The outcome is unknown (timeout, 5xx, unreadable answer). The same request can be retried safely. */
public class BankUnavailableException extends RuntimeException {
    public BankUnavailableException(String message) {
        super(message);
    }

    public BankUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}