package rs.ac.uns.sep.team15.psp.bank.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record BankInitResponse(
        String paymentId,
        String paymentUrl,
        String status,
        Instant expiresAt,
        BigDecimal amount,
        String currency,
        BigDecimal amountRsd,
        BigDecimal exchangeRate) {}