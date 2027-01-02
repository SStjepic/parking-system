package rs.ac.uns.sep.team15.psp.paypal.client;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PayPalCaptureResponse(
        String id,
        String status,
        @JsonProperty("update_time") Instant updateTime,
        @JsonProperty("purchase_units") List<PurchaseUnit> purchaseUnits) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PurchaseUnit(
            @JsonProperty("reference_id") String referenceId,
            Payments payments) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Payments(List<Capture> captures) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Capture(
            String id,
            String status,
            PayPalAmount amount,
            @JsonProperty("create_time") Instant createTime) {}
}
