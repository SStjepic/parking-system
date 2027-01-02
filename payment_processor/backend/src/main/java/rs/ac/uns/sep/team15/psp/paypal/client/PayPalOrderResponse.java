package rs.ac.uns.sep.team15.psp.paypal.client;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PayPalOrderResponse(String id, String status, List<Link> links) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Link(String rel, String href) {}
}
