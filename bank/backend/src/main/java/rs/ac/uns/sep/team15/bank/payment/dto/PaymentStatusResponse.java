package rs.ac.uns.sep.team15.bank.payment.dto;

public record PaymentStatusResponse(
        String merchantId,
        String stan,
        String pspTimestamp,
        String status,
        String globalTransactionId,
        String acquirerTimestamp,
        String amount,
        String currency,
        String amountRsd,
        String failureReason,
        String persistedStatus) {
}