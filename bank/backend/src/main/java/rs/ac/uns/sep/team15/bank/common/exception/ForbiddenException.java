package rs.ac.uns.sep.team15.bank.common.exception;

public class ForbiddenException extends RuntimeException {
    public ForbiddenException(){
        super("Forbidden");
    }
    public ForbiddenException(String message) {
        super(message);
    }
}
