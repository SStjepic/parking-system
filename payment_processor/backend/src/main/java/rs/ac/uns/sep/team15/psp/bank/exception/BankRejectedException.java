package rs.ac.uns.sep.team15.psp.bank.exception;

/** The bank gave a definitive negative answer (or an unusable one). Retrying will not help. */
public class BankRejectedException extends RuntimeException {
    public BankRejectedException(String message) {
        super(message);
    }
}