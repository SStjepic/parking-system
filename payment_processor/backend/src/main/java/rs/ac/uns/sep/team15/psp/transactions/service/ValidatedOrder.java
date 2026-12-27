package rs.ac.uns.sep.team15.psp.transactions.service;

import java.math.BigDecimal;
import java.time.Instant;

/** A request that passed all checks; amount is already scaled to the currency's digits. */
public record ValidatedOrder(String merchantOrderId, BigDecimal amount, String currency,
                             Instant merchantTimestamp) {}