package rs.ac.uns.sep.team15.parkingsystem.payment.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspTransactionStatus;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PspStatusResponse(String merchantOrderId, String pspTransactionId, PspTransactionStatus status,
        BigDecimal amount, String currency, Instant occurredAt) {
}
