package rs.ac.uns.sep.team15.psp.bank.dto;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record BankCurrencyConversionResponse(
        BigDecimal rate,
        String currency,
        BigDecimal amountRsd) {}
