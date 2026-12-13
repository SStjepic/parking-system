package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.time.Instant;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspTransactionStatus;

/**
 * A final PSP status for one order, from a verified webhook (later also from the status query).
 * {@code source} names where it came from, for the history rows; {@code receivedAt} is when parking learned it.
 */
public record PaymentResult(
        String pspTransactionId,
        PspTransactionStatus status,
        Money amount,
        Instant occurredAt,
        String source,
        Instant receivedAt
) {
}
