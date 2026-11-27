package rs.ac.uns.sep.team15.bank.common.exception;

public class ServiceUnavailableException extends RuntimeException {

    public ServiceUnavailableException() {
        super("Service unavailable");
    }

    public ServiceUnavailableException(String message) {
        super(message);
    }
}