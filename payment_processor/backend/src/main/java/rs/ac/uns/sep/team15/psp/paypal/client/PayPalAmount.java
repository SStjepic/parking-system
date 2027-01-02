package rs.ac.uns.sep.team15.psp.paypal.client;

import com.fasterxml.jackson.annotation.JsonProperty;

public record PayPalAmount(
        @JsonProperty("currency_code") String currencyCode,
        String value) {}
