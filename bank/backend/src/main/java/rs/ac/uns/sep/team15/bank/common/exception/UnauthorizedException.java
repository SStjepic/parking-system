package rs.ac.uns.sep.team15.bank.common.exception;

public class UnauthorizedException extends RuntimeException {
    public UnauthorizedException() {
        super("Unauthorized");
    }
    public UnauthorizedException(String message) {
        super(message);
    }

}
