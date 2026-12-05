package rs.ac.uns.sep.team15.bank.foreign.exchange.service;

import java.math.BigDecimal;

public record Conversion(BigDecimal originalAmount, String currency, BigDecimal rate, BigDecimal amountRsd) {
}
