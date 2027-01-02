package rs.ac.uns.sep.team15.psp.paypal.service;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.psp.bank.client.BankCurrencyConversionClient;
import rs.ac.uns.sep.team15.psp.paypal.exception.PayPalRejectedException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PayPalCurrencyConverterTests {

    @Test
    void convertsRsdUsingStoredBankRateAndRoundsToUsdMinorUnits() {
        BankCurrencyConversionClient bank = mock(BankCurrencyConversionClient.class);
        when(bank.rateToRsd("USD")).thenReturn(new BigDecimal("117.50000000"));

        var quote = new PayPalCurrencyConverter(bank).quote(new BigDecimal("100.00"), "RSD");

        assertThat(quote.amount()).isEqualByComparingTo("0.85");
        assertThat(quote.currency()).isEqualTo("USD");
        assertThat(quote.sourceRateToRsd()).isEqualByComparingTo("1");
        assertThat(quote.targetRateToRsd()).isEqualByComparingTo("117.50000000");
        verify(bank).rateToRsd("USD");
    }

    @Test
    void convertsOtherSupportedCurrenciesThroughRsd() {
        BankCurrencyConversionClient bank = mock(BankCurrencyConversionClient.class);
        when(bank.rateToRsd("EUR")).thenReturn(new BigDecimal("120.00000000"));
        when(bank.rateToRsd("USD")).thenReturn(new BigDecimal("117.50000000"));

        var quote = new PayPalCurrencyConverter(bank).quote(new BigDecimal("10.00"), "EUR");

        assertThat(quote.amount()).isEqualByComparingTo("10.21");
        verify(bank).rateToRsd("EUR");
        verify(bank).rateToRsd("USD");
    }

    @Test
    void rejectsAmountsThatRoundDownToZeroUsd() {
        BankCurrencyConversionClient bank = mock(BankCurrencyConversionClient.class);
        when(bank.rateToRsd("USD")).thenReturn(new BigDecimal("117.50000000"));

        assertThatThrownBy(() -> new PayPalCurrencyConverter(bank)
                .quote(new BigDecimal("0.01"), "RSD"))
                .isInstanceOf(PayPalRejectedException.class);
    }
}
