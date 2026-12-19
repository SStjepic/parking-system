package rs.ac.uns.sep.team15.psp.integration.exception;

import java.util.Map;

import lombok.Getter;

@Getter
public class InvalidIntegrationUrlException extends RuntimeException {

    private final Map<String, String> fieldErrors;

    public InvalidIntegrationUrlException(Map<String, String> fieldErrors) {
        super("URLs are in correct format");
        this.fieldErrors = fieldErrors;
    }
}