package rs.ac.uns.sep.team15.psp.bank.exception;

import org.springframework.http.HttpStatus;

import lombok.Getter;

@Getter
public class BankCallbackException extends RuntimeException {

    private final HttpStatus status;

    public BankCallbackException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public static BankCallbackException unauthorized() {
        return new BankCallbackException(HttpStatus.UNAUTHORIZED, "Invalid callback signature");
    }

    public static BankCallbackException badRequest(String message) {
        return new BankCallbackException(HttpStatus.BAD_REQUEST, message);
    }
}