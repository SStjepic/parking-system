package rs.ac.uns.sep.team15.parkingsystem.payment.dto;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspTransactionStatus;

/**
 * Body of {@code POST /api/payments/webhook} (contract: docs/api/psp-parking.md). Unknown fields are ignored.
 *
 * @param eventId unique per event, the same in every retry. Must equal {@code X-Event-Id}.
 * @param type {@code PAYMENT}, the only type in this contract version.
 * @param status a final status; {@code CREATED} and {@code PENDING} are never sent.
 * @param amount the amount as initialized, never converted. A decimal string.
 * @param occurredAt when the PSP reached this status; for {@code SUCCESS}, when the funds were confirmed.
 * @param paymentMethod {@code null} if the buyer never chose a method.
 * @param globalTransactionId the bank's {@code GLOBAL_TRANSACTION_ID}, for card and QR successes only.
 */
public record PaymentWebhook(
        @NotBlank @Size(max = 64) String eventId,
        @NotNull @Pattern(regexp = "PAYMENT") String type,
        @NotBlank @Size(max = 64) String merchantOrderId,
        @NotBlank @Size(max = 64) String pspTransactionId,
        @NotNull PspTransactionStatus status,
        @NotNull BigDecimal amount,
        @NotNull @Pattern(regexp = "[A-Z]{3}") String currency,
        @NotNull Instant occurredAt,
        @Pattern(regexp = "CARD|QR|PAYPAL|CRYPTO") String paymentMethod,
        @Size(max = 64) String globalTransactionId
) {
}
