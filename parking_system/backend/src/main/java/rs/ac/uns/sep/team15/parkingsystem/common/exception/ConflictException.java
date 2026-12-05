package rs.ac.uns.sep.team15.parkingsystem.common.exception;

public class ConflictException extends RuntimeException {

    public ConflictException() {
        super("Conflict");
    }

    public ConflictException(String message) {
        super(message);
    }

}
