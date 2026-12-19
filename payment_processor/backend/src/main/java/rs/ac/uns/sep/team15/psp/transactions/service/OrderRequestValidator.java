package rs.ac.uns.sep.team15.psp.transactions.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import rs.ac.uns.sep.team15.psp.transactions.dto.InitTransactionRequest;
import rs.ac.uns.sep.team15.psp.transactions.exception.InvalidTransactionRequestException;

/** Business checks that need more than annotations: supported currency and decimal places. */
@Component
public class OrderRequestValidator {

    // Sanity limit; also keeps values inside numeric(19,4).
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");

    private final Set<String> supportedCurrencies;

    public OrderRequestValidator(
            @Value("${psp.transactions.supported-currencies:RSD,EUR,USD}") Set<String> supportedCurrencies) {
        // Fail at startup, not at the first payment, if the configuration contains a bad code.
        supportedCurrencies.forEach(Currency::getInstance);
        this.supportedCurrencies = supportedCurrencies;
    }

    public ValidatedOrder validate(InitTransactionRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        String currency = request.currency();
        BigDecimal amount = request.amount();

        Integer fractionDigits = null;
        if (supportedCurrencies.contains(currency)) {
            fractionDigits = Currency.getInstance(currency).getDefaultFractionDigits();
        } else {
            errors.put("currency", "Unsupported currency");
        }

        if (amount.compareTo(MAX_AMOUNT) > 0) {
            errors.put("amount", "Amount is too large");
        } else if (fractionDigits != null && amount.stripTrailingZeros().scale() > fractionDigits) {
            errors.put("amount", "At most " + fractionDigits + " decimal places are allowed for " + currency);
        }

        if (!errors.isEmpty()) {
            throw new InvalidTransactionRequestException(errors);
        }

        return new ValidatedOrder(
                request.merchantOrderId(),
                amount.setScale(fractionDigits, RoundingMode.UNNECESSARY),
                currency,
                request.merchantTimestamp());
    }
}