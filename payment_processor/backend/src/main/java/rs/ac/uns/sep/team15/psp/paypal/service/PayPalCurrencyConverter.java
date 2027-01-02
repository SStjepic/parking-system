package rs.ac.uns.sep.team15.psp.paypal.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;

import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.bank.client.BankCurrencyConversionClient;
import rs.ac.uns.sep.team15.psp.paypal.exception.PayPalRejectedException;
import rs.ac.uns.sep.team15.psp.paypal.model.PayPalCurrencyQuote;

@Service
@RequiredArgsConstructor
public class PayPalCurrencyConverter {

    private static final String PAYPAL_CURRENCY = "USD";
    private static final String RSD = "RSD";

    private final BankCurrencyConversionClient bankConversionClient;

    public PayPalCurrencyQuote quote(BigDecimal amount, String currency) {
        BigDecimal sourceRate = RSD.equals(currency)
                ? BigDecimal.ONE
                : bankConversionClient.rateToRsd(currency);
        BigDecimal targetRate = PAYPAL_CURRENCY.equals(currency)
                ? sourceRate
                : bankConversionClient.rateToRsd(PAYPAL_CURRENCY);

        int fractionDigits = Currency.getInstance(PAYPAL_CURRENCY).getDefaultFractionDigits();
        BigDecimal providerAmount = amount.multiply(sourceRate)
                .divide(targetRate, fractionDigits, RoundingMode.HALF_UP);
        if (providerAmount.signum() <= 0) {
            throw new PayPalRejectedException("The transaction amount is too small for PayPal");
        }
        return new PayPalCurrencyQuote(providerAmount, PAYPAL_CURRENCY, sourceRate, targetRate);
    }
}
