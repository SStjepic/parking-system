package rs.ac.uns.sep.team15.psp.transactions.exception;

import org.springframework.http.HttpStatus;

import lombok.Getter;

@Getter
public class TransactionException extends RuntimeException {

    private final HttpStatus status;
    private final String reason;

    private TransactionException(HttpStatus status, String reason, String message) {
        super(message);
        this.status = status;
        this.reason = reason;
    }

    public static TransactionException notFound() {
        return new TransactionException(HttpStatus.NOT_FOUND, "TRANSACTION_NOT_FOUND", "Transaction not found");
    }

    public static TransactionException orderConflict() {
        return new TransactionException(HttpStatus.CONFLICT, "ORDER_CONFLICT",
                "Order already exists with a different amount or currency");
    }

    public static TransactionException invalidState() {
        return new TransactionException(HttpStatus.CONFLICT, "INVALID_STATE",
                "Transaction cannot be changed in its current state");
    }

    public static TransactionException methodNotAvailable() {
        return new TransactionException(HttpStatus.CONFLICT, "METHOD_NOT_AVAILABLE",
                "Payment method is not available for this merchant");
    }

    public static TransactionException expired() {
        return new TransactionException(HttpStatus.GONE, "PAYMENT_EXPIRED",
                "The payment window has expired");
    }

    public static TransactionException paymentProviderRejected() {
        return new TransactionException(HttpStatus.BAD_GATEWAY, "PAYMENT_PROVIDER_ERROR",
                "The payment provider rejected the request");
    }

    public static TransactionException paymentProviderUnavailable() {
        return new TransactionException(HttpStatus.SERVICE_UNAVAILABLE, "PAYMENT_PROVIDER_UNAVAILABLE",
                "The payment provider is temporarily unavailable, please try again");
    }

    public static TransactionException merchantNotConfigured() {
        return new TransactionException(HttpStatus.CONFLICT, "MERCHANT_NOT_CONFIGURED",
                "The merchant is not fully configured for bank payments");
    }
}