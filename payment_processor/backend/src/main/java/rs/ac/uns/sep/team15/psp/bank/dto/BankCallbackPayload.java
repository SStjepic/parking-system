package rs.ac.uns.sep.team15.psp.bank.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import rs.ac.uns.sep.team15.psp.bank.model.BankPaymentStatus;

@JsonIgnoreProperties(ignoreUnknown = true)
public record BankCallbackPayload(
        String eventId,
        String merchantId,
        String stan,
        Instant pspTimestamp,
        BankPaymentStatus status,
        String globalTransactionId,
        Instant acquirerTimestamp,
        BigDecimal amount,
        String currency,
        BigDecimal amountRsd,
        String failureReason) {}