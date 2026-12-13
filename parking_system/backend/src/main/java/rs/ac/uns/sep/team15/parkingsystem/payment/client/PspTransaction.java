package rs.ac.uns.sep.team15.parkingsystem.payment.client;

/** A checked PSP init response. {@code paymentUrl} is {@code null} once the transaction is final. */
public record PspTransaction(String pspTransactionId, PspTransactionStatus status, String paymentUrl) {
}
