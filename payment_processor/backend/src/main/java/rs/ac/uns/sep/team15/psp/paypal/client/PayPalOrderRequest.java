package rs.ac.uns.sep.team15.psp.paypal.client;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

public record PayPalOrderRequest(
        String intent,
        @JsonProperty("purchase_units") List<PurchaseUnit> purchaseUnits,
        @JsonProperty("payment_source") PaymentSource paymentSource) {

    public record PurchaseUnit(
            @JsonProperty("reference_id") String referenceId,
            PayPalAmount amount) {}

    public record PaymentSource(PayPal paypal) {}

    public record PayPal(@JsonProperty("experience_context") ExperienceContext experienceContext) {}

    public record ExperienceContext(
            @JsonProperty("return_url") String returnUrl,
            @JsonProperty("cancel_url") String cancelUrl,
            @JsonProperty("user_action") String userAction) {}
}
