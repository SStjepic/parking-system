package rs.ac.uns.sep.team15.psp.paypal.client;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import rs.ac.uns.sep.team15.psp.paypal.exception.PayPalRejectedException;

class PayPalClientTests {

    private static final String BASE_URL = "https://api-m.sandbox.paypal.com";
    private static final String CLIENT_ID = "merchant-client";
    private static final String CLIENT_SECRET = "merchant-secret";

    private MockRestServiceServer server;
    private PayPalClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        client = new PayPalClient(builder.build(), JsonMapper.builder().build());
    }

    @Test
    void createsAnOrderWithMerchantCredentialsAndServerReturnUrls() {
        expectToken();
        server.expect(requestTo(BASE_URL + "/v2/checkout/orders"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer access-token"))
                .andExpect(header("PayPal-Request-Id", "create-request-1"))
                .andExpect(jsonPath("$.intent").value("CAPTURE"))
                .andExpect(jsonPath("$.purchase_units[0].reference_id").value("transaction-reference"))
                .andExpect(jsonPath("$.purchase_units[0].amount.currency_code").value("USD"))
                .andExpect(jsonPath("$.purchase_units[0].amount.value").value("12.34"))
                .andExpect(jsonPath("$.payment_source.paypal.experience_context.return_url")
                        .value("http://localhost:5173/pay/payment-token/return"))
                .andExpect(jsonPath("$.payment_source.paypal.experience_context.cancel_url")
                        .value("http://localhost:5173/pay/payment-token/return?paypal=cancel"))
                .andRespond(withSuccess("""
                        {
                          "id": "5O190127TN364715T",
                          "status": "PAYER_ACTION_REQUIRED",
                          "links": [
                            {"rel": "payer-action", "href": "https://www.sandbox.paypal.com/checkoutnow?token=5O190127TN364715T"}
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        PayPalOrderResult result = client.createOrder(credentials(), "create-request-1",
                new PayPalOrderRequest("CAPTURE",
                        List.of(new PayPalOrderRequest.PurchaseUnit(
                                "transaction-reference", new PayPalAmount("USD", "12.34"))),
                        new PayPalOrderRequest.PaymentSource(new PayPalOrderRequest.PayPal(
                                new PayPalOrderRequest.ExperienceContext(
                                        "http://localhost:5173/pay/payment-token/return",
                                        "http://localhost:5173/pay/payment-token/return?paypal=cancel",
                                        "PAY_NOW")))));

        assertThat(result.orderId()).isEqualTo("5O190127TN364715T");
        assertThat(result.approvalUrl()).startsWith("https://www.sandbox.paypal.com/");
        server.verify();
    }

    @Test
    void capturesOnlyTheExpectedCompletedOrderAndAmount() {
        expectToken();
        server.expect(requestTo(BASE_URL + "/v2/checkout/orders/5O190127TN364715T/capture"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("PayPal-Request-Id", "capture-request-1"))
                .andExpect(header("Prefer", "return=representation"))
                .andExpect(content().json("{}"))
                .andRespond(withSuccess("""
                        {
                          "id": "5O190127TN364715T",
                          "status": "COMPLETED",
                          "purchase_units": [
                            {
                              "reference_id": "transaction-reference",
                              "payments": {
                                "captures": [
                                  {
                                    "id": "capture-123",
                                    "status": "COMPLETED",
                                    "amount": {"currency_code": "USD", "value": "12.34"}
                                  }
                                ]
                              }
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        PayPalCaptureResult result = client.captureOrder(credentials(), "5O190127TN364715T",
                "capture-request-1", "transaction-reference", new BigDecimal("12.34"), "USD");

        assertThat(result.completed()).isTrue();
        assertThat(result.captureId()).isEqualTo("capture-123");
        server.verify();
    }

    @Test
    void rejectsACompletedCaptureWithAnAmountMismatch() {
        expectToken();
        server.expect(requestTo(BASE_URL + "/v2/checkout/orders/5O190127TN364715T/capture"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {
                          "id": "5O190127TN364715T",
                          "status": "COMPLETED",
                          "purchase_units": [
                            {
                              "reference_id": "transaction-reference",
                              "payments": {
                                "captures": [
                                  {
                                    "id": "capture-123",
                                    "status": "COMPLETED",
                                    "amount": {"currency_code": "USD", "value": "12.35"}
                                  }
                                ]
                              }
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.captureOrder(credentials(), "5O190127TN364715T",
                "capture-request-1", "transaction-reference", new BigDecimal("12.34"), "USD"))
                .isInstanceOf(PayPalRejectedException.class);
        server.verify();
    }

    private void expectToken() {
        String basic = Base64.getEncoder().encodeToString(
                (CLIENT_ID + ":" + CLIENT_SECRET).getBytes(StandardCharsets.UTF_8));
        server.expect(requestTo(BASE_URL + "/v1/oauth2/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Basic " + basic))
                .andExpect(content().string("grant_type=client_credentials"))
                .andRespond(withSuccess("{\"access_token\":\"access-token\",\"expires_in\":300}",
                        MediaType.APPLICATION_JSON));
    }

    private PayPalCredentials credentials() {
        return new PayPalCredentials(CLIENT_ID, CLIENT_SECRET);
    }
}
