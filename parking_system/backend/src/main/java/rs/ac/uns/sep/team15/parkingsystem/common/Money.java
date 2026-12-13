package rs.ac.uns.sep.team15.parkingsystem.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.persistence.Embeddable;

/**
 * An amount in an ISO 4217 currency, always at the currency's scale.
 * The amount is a JSON string ({@code "300.00"}), so clients never see it as a binary float.
 */
@Embeddable
public record Money(
        @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal amount,
        String currency
) {

    public Money {
        if (amount == null || currency == null) {
            throw new IllegalArgumentException("Amount and currency are required");
        }
        int digits = Currency.getInstance(currency).getDefaultFractionDigits();
        if (digits < 0) {
            throw new IllegalArgumentException("Not a real currency: " + currency);
        }
        if (amount.scale() > digits) {
            throw new IllegalArgumentException("Amount " + amount + " has more decimals than " + currency + " allows");
        }
        amount = amount.setScale(digits, RoundingMode.UNNECESSARY);
    }

    public Money times(int factor) {
        return new Money(amount.multiply(BigDecimal.valueOf(factor)), currency);
    }
}
