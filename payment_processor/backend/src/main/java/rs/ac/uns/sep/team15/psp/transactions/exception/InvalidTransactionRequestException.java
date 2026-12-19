package rs.ac.uns.sep.team15.psp.transactions.exception;

import java.util.Map;

import lombok.Getter;

@Getter
public class InvalidTransactionRequestException extends RuntimeException {

    private final Map<String, String> fieldErrors;

    public InvalidTransactionRequestException(Map<String, String> fieldErrors) {
        super("Request validation failed");
        this.fieldErrors = fieldErrors;
    }
}