package rs.ac.uns.sep.team15.psp.paypal.model;

import java.math.BigDecimal;

public record PayPalCurrencyQuote(
        BigDecimal amount,
        String currency,
        BigDecimal sourceRateToRsd,
        BigDecimal targetRateToRsd) {}
