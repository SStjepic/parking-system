package rs.ac.uns.sep.team15.psp.transactions.dto;

import java.util.Map;

import org.springframework.http.HttpStatus;

/**
 * Error body defined by the Parking -> PSP contract: { code, message, errors }.
 * "reason" is an additive, machine-readable field for our own frontend; consumers
 * that follow the contract ignore it and branch on the HTTP status only.
 */
public record ApiErrorResponse(int code, String message, Map<String, String> errors, String reason) {

    public static ApiErrorResponse of(HttpStatus status, String message, String reason) {
        return new ApiErrorResponse(status.value(), message, Map.of(), reason);
    }

    public static ApiErrorResponse validation(Map<String, String> fieldErrors) {
        return new ApiErrorResponse(HttpStatus.BAD_REQUEST.value(), "Request validation failed",
                fieldErrors, "VALIDATION_FAILED");
    }
}
