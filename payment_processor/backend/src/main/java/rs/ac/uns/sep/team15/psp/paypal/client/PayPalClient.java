package rs.ac.uns.sep.team15.psp.paypal.client;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import rs.ac.uns.sep.team15.psp.paypal.client.PayPalCaptureResponse.Capture;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalCaptureResponse.Payments;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalCaptureResponse.PurchaseUnit;
import rs.ac.uns.sep.team15.psp.paypal.exception.PayPalRejectedException;
import rs.ac.uns.sep.team15.psp.paypal.exception.PayPalUnavailableException;
import tools.jackson.databind.ObjectMapper;

@Component
public class PayPalClient {

    private static final Set<String> APPROVAL_HOSTS =
            Set.of("www.paypal.com", "www.sandbox.paypal.com");
    private static final String OAUTH_PATH = "/v1/oauth2/token";
    private static final String ORDERS_PATH = "/v2/checkout/orders";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public PayPalClient(@Qualifier("paypalRestClient") RestClient restClient,
                        ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }
    public PayPalOrderResult createOrder(PayPalCredentials credentials, String requestId,
                                         PayPalOrderRequest request) {
        String accessToken = accessToken(credentials);
        PayPalOrderResponse response;
        try {
            response = restClient.post()
                    .uri(ORDERS_PATH)
                    .headers(headers -> {
                        headers.setBearerAuth(accessToken);
                        headers.set("PayPal-Request-Id", requestId);
                    })
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .exchange((httpRequest, httpResponse) ->
                            responseBody(httpResponse, PayPalOrderResponse.class, "create order"));
        } catch (ResourceAccessException exception) {
            throw unavailable("PayPal order creation outcome is unknown", exception);
        } catch (RestClientException exception) {
            throw unavailable("Unreadable PayPal order creation response", exception);
        }

        if (response == null || !validOrderId(response.id())
                || !Set.of("CREATED", "PAYER_ACTION_REQUIRED").contains(response.status())) {
            throw new PayPalRejectedException("PayPal returned an invalid order response");
        }
        String approvalUrl = response.links() == null ? null : response.links().stream()
                .filter(link -> "approve".equals(link.rel()) || "payer-action".equals(link.rel()))
                .map(PayPalOrderResponse.Link::href)
                .filter(this::isAllowedApprovalUrl)
                .findFirst()
                .orElse(null);
        if (approvalUrl == null) {
            throw new PayPalRejectedException("PayPal order has no valid approval link");
        }
        return new PayPalOrderResult(response.id(), approvalUrl);
    }

    public PayPalCaptureResult captureOrder(PayPalCredentials credentials, String orderId, String requestId,
                                            String transactionReference, BigDecimal expectedAmount,
                                            String expectedCurrency) {
        if (!validOrderId(orderId)) {
            throw new PayPalRejectedException("Invalid PayPal order reference");
        }
        String accessToken = accessToken(credentials);
        PayPalCaptureResponse response;
        try {
            response = restClient.post()
                    .uri(ORDERS_PATH + "/{orderId}/capture", orderId)
                    .headers(headers -> {
                        headers.setBearerAuth(accessToken);
                        headers.set("PayPal-Request-Id", requestId);
                        headers.set("Prefer", "return=representation");
                    })
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(java.util.Map.of())
                    .exchange((httpRequest, httpResponse) ->
                            responseBody(httpResponse, PayPalCaptureResponse.class, "capture order"));
        } catch (ResourceAccessException exception) {
            throw unavailable("PayPal capture outcome is unknown", exception);
        } catch (RestClientException exception) {
            throw unavailable("Unreadable PayPal capture response", exception);
        }

        if (response == null || !orderId.equals(response.id())) {
            throw new PayPalRejectedException("PayPal capture response does not match the order");
        }
        if (!"COMPLETED".equals(response.status())) {
            return new PayPalCaptureResult(null, response.updateTime(), false);
        }

        Capture capture = completedCapture(response.purchaseUnits(), transactionReference);
        if (capture == null || capture.amount() == null
                || !expectedCurrency.equals(capture.amount().currencyCode())
                || !matchesAmount(expectedAmount, capture.amount().value())) {
            throw new PayPalRejectedException("PayPal capture amount does not match the stored order");
        }
        if (capture.id() == null || capture.id().isBlank()) {
            throw new PayPalRejectedException("PayPal capture response has no capture reference");
        }
        return new PayPalCaptureResult(capture.id(),
                capture.createTime() == null ? response.updateTime() : capture.createTime(), true);
    }

    private String accessToken(PayPalCredentials credentials) {
        try {
            TokenResponse response = restClient.post()
                    .uri(OAUTH_PATH)
                    .headers(headers -> headers.setBasicAuth(
                            credentials.clientId(), credentials.clientSecret(), StandardCharsets.UTF_8))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON)
                    .body("grant_type=client_credentials")
                    .exchange((request, httpResponse) ->
                            responseBody(httpResponse, TokenResponse.class, "OAuth token request"));
            if (response == null || response.accessToken() == null || response.accessToken().isBlank()) {
                throw new PayPalRejectedException("PayPal returned an invalid OAuth response");
            }
            return response.accessToken();
        } catch (ResourceAccessException exception) {
            throw unavailable("PayPal OAuth service is unavailable", exception);
        } catch (RestClientException exception) {
            throw unavailable("Unreadable PayPal OAuth response", exception);
        }
    }

    private <T> T responseBody(org.springframework.http.client.ClientHttpResponse response,
                               Class<T> bodyType, String operation) throws java.io.IOException {
        int status = response.getStatusCode().value();
        if (status == 200 || status == 201) {
            return objectMapper.readValue(response.getBody(), bodyType);
        }
        if (status >= 500 || status == 408 || status == 429) {
            throw new PayPalUnavailableException("PayPal " + operation + " answered " + status);
        }
        throw new PayPalRejectedException("PayPal " + operation + " was rejected with HTTP " + status);
    }

    private Capture completedCapture(List<PurchaseUnit> units, String reference) {
        if (units == null || units.size() != 1) {
            return null;
        }
        PurchaseUnit unit = units.getFirst();
        if (!reference.equals(unit.referenceId())) {
            return null;
        }
        Payments payments = unit.payments();
        if (payments == null || payments.captures() == null || payments.captures().size() != 1) {
            return null;
        }
        Capture capture = payments.captures().getFirst();
        return "COMPLETED".equals(capture.status()) ? capture : null;
    }

    private boolean matchesAmount(BigDecimal expected, String actual) {
        if (actual == null) return false;
        try {
            return expected.compareTo(new BigDecimal(actual)) == 0;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private boolean validOrderId(String orderId) {
        return orderId != null && orderId.matches("[A-Z0-9]{1,36}");
    }

    private boolean isAllowedApprovalUrl(String href) {
        if (href == null) return false;
        try {
            java.net.URI uri = java.net.URI.create(href);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && APPROVAL_HOSTS.contains(uri.getHost())
                    && uri.getUserInfo() == null;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private PayPalUnavailableException unavailable(String message, Throwable cause) {
        return new PayPalUnavailableException(message, cause);
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    private record TokenResponse(
            @com.fasterxml.jackson.annotation.JsonProperty("access_token") String accessToken) {}
}
