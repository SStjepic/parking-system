package rs.ac.uns.sep.team15.parkingsystem.payment.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * Body of {@code POST /api/merchant/transactions} (docs/api/parking-psp.md). Exactly these four fields:
 * the PSP knows the merchant from the API key and keeps every URL in its own configuration.
 *
 * @param amount            at the currency's scale, sent as a decimal string
 * @param merchantTimestamp when parking created the order; the same value on every retry
 */
public record PspInitRequest(
        String merchantOrderId,
        @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal amount,
        String currency,
        Instant merchantTimestamp
) {
}
