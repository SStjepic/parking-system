package rs.ac.uns.sep.team15.bank.payment.dto;

public record InitPaymentResponse(
        String paymentId,
        String paymentUrl,
        String status,
        String expiresAt,
        String amount,
        String currency,
        String amountRsd,
        String exchangeRate) {
}