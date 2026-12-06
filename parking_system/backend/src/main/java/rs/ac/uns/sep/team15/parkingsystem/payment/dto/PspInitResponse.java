package rs.ac.uns.sep.team15.parkingsystem.payment.dto;

import java.math.BigDecimal;
import java.time.Instant;


/**
 * Response of {@code POST /api/merchant/transactions} (docs/api/parking-psp.md). Unknown fields are ignored.
 * Nothing here is trusted until {@code PspClient} has checked it against the order.
 *
 * @param status     kept as a string, so an unknown value is a contract error and not a parse failure
 * @param paymentUrl the PSP page the buyer is sent to; {@code null} once the transaction is final
 * @param expiresAt  deadline to choose a payment method (not used by parking yet)
 */
public record PspInitResponse(
        String pspTransactionId,
        String merchantOrderId,
        String status,
        BigDecimal amount,
        String currency,
        String paymentUrl,
        Instant expiresAt
) {
}
