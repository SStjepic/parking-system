package rs.ac.uns.sep.team15.bank.common.exception;

public class GoneException extends RuntimeException {
    public GoneException() {
        super("Gone");
    }
    public GoneException(String message) {
        super(message);
    }
}
