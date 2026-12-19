package rs.ac.uns.sep.team15.psp.common.exception.handler;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import rs.ac.uns.sep.team15.psp.bank.exception.BankCallbackException;
import rs.ac.uns.sep.team15.psp.bank.exception.BankRejectedException;
import rs.ac.uns.sep.team15.psp.common.dto.ErrorResponse;
import rs.ac.uns.sep.team15.psp.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.psp.common.exception.InternalServerErrorException;
import rs.ac.uns.sep.team15.psp.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.psp.common.exception.UnauthorizedException;
import rs.ac.uns.sep.team15.psp.integration.exception.InvalidIntegrationUrlException;
import rs.ac.uns.sep.team15.psp.payment.exception.InvalidPaymentConfigException;
import rs.ac.uns.sep.team15.psp.payment.exception.PaymentMethodException;
import rs.ac.uns.sep.team15.psp.transactions.dto.ApiErrorResponse;
import rs.ac.uns.sep.team15.psp.transactions.exception.InvalidTransactionRequestException;
import rs.ac.uns.sep.team15.psp.transactions.exception.TransactionException;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(NotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse(404, exception.getMessage()));
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(BadRequestException exception) {
        return ResponseEntity.badRequest().body(new ErrorResponse(400, exception.getMessage()));
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ErrorResponse> handleUnauthorized(UnauthorizedException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorResponse(401, exception.getMessage()));
    }

    @ExceptionHandler({InternalServerErrorException.class, Exception.class})
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception exception) {
        log.error("Internal server error", exception);
        return ResponseEntity.internalServerError().body(new ErrorResponse(500, "Internal server error"));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors()
                .forEach(error -> errors.put(error.getField(), error.getDefaultMessage()));
        exception.getBindingResult().getGlobalErrors()
                .forEach(error -> errors.put(error.getObjectName(), error.getDefaultMessage()));
        return handleExceptionInternal(exception,
                new ErrorResponse(status.value(), "Validation failed", errors), headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        // Keep Spring MVC statuses and headers (404, 405, 415, etc.) in our JSON format.
        HttpStatus httpStatus = HttpStatus.resolve(status.value());
        String message = httpStatus != null ? httpStatus.getReasonPhrase() : "Request failed";
        Object response = body instanceof ErrorResponse ? body : new ErrorResponse(status.value(), message);
        return super.handleExceptionInternal(exception, response, headers, status, request);
    }

    @ExceptionHandler(PaymentMethodException.class)
    ProblemDetail handle(PaymentMethodException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(e.getStatus(), e.getMessage());
        pd.setProperty("code", e.getErrorCode());
        if (e instanceof InvalidPaymentConfigException ice) {
            pd.setProperty("errors", ice.getFieldErrors());
        }
        return pd;
    }

    @ExceptionHandler(InvalidIntegrationUrlException.class)
    ProblemDetail invalidUrls(InvalidIntegrationUrlException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        pd.setProperty("code", "INVALID_URLS");
        pd.setProperty("errors", e.getFieldErrors());
        return pd;
    }

    @ExceptionHandler(TransactionException.class)
    ResponseEntity<ApiErrorResponse> handleTransaction(TransactionException e) {
        return ResponseEntity.status(e.getStatus())
                .body(ApiErrorResponse.of(e.getStatus(), e.getMessage(), e.getReason()));
    }

    @ExceptionHandler(InvalidTransactionRequestException.class)
    ResponseEntity<ApiErrorResponse> handleInvalidRequest(InvalidTransactionRequestException e) {
        return ResponseEntity.badRequest().body(ApiErrorResponse.validation(e.getFieldErrors()));
    }

    @ExceptionHandler(BankCallbackException.class)
    ResponseEntity<ApiErrorResponse> handle(BankCallbackException e) {
        return ResponseEntity.status(e.getStatus())
                .body(ApiErrorResponse.of(e.getStatus(), e.getMessage(), "BANK_CALLBACK_REJECTED"));
    }
}
