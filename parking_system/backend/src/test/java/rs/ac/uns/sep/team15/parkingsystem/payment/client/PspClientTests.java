package rs.ac.uns.sep.team15.parkingsystem.payment.client;

import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.restclient.test.autoconfigure.RestClientTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.InternalServerErrorException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.ServiceUnavailableException;
import rs.ac.uns.sep.team15.parkingsystem.payment.dto.PspRefundAcknowledgement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@RestClientTest(components = PspClient.class,
        properties = {"psp.base-url=http://psp.test", "psp.api-key=" + PspClientTests.KEY})
@ExtendWith(OutputCaptureExtension.class)
class PspClientTests {

    static final String KEY = "psp_sk_test-key";
    private static final String URL = "http://psp.test/api/merchant/transactions";
    private static final String REFUND_URL = URL + "/" + "3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f" + "/refund";
    private static final UUID ORDER = UUID.fromString("3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f");
    private static final Money AMOUNT = new Money(new BigDecimal("300.00"), "RSD");
    private static final Instant CREATED_AT = Instant.parse("2027-01-18T16:30:00.123Z");

    @Autowired
    private PspClient client;

    @Autowired
    private MockRestServiceServer server;

    @AfterEach
    void verifyServer(CapturedOutput output) {
        server.verify();
        assertThat(output.getAll()).doesNotContain(KEY);
    }

    @Test
    void readsMerchantStatusWithBearerKey() {
        server.expect(requestTo(URL + "/" + ORDER))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer " + KEY))
                .andRespond(withSuccess("""
                        {"merchantOrderId":"%s","pspTransactionId":"psp-1","status":"SUCCESS",
                         "amount":300.00,"currency":"RSD","occurredAt":"%s"}
                        """.formatted(ORDER, CREATED_AT), MediaType.APPLICATION_JSON));

        var snapshot = client.status(ORDER).orElseThrow();
        assertThat(snapshot.status()).isEqualTo(PspTransactionStatus.SUCCESS);
        assertThat(snapshot.occurredAt()).isEqualTo(CREATED_AT);
    }

    @Test
    void doesNotTurnMissingMerchantStatusIntoPaymentFailure() {
        server.expect(requestTo(URL + "/" + ORDER)).andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(client.status(ORDER)).isEmpty();
    }

    @Test
    void sendsBearerKeyAndExactlyFourFields() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer " + KEY))
                .andExpect(header("Content-Type", MediaType.APPLICATION_JSON_VALUE))
                .andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE))
                .andExpect(content().json("""
                        {"merchantOrderId":"3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f","amount":"300.00",
                         "currency":"RSD","merchantTimestamp":"2027-01-18T16:30:00.123Z"}""",
                        org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                        .body(response("CREATED", "300.00", "\"http://localhost:5173/pay/abc\"")));

        PspTransaction transaction = client.initTransaction(ORDER, AMOUNT, CREATED_AT);

        assertThat(transaction).isEqualTo(
                new PspTransaction("psp-1", PspTransactionStatus.CREATED, "http://localhost:5173/pay/abc"));
    }

    @Test
    void requestsAnIdempotentFullRefundWithoutSendingClientControlledAmount() {
        server.expect(requestTo(REFUND_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer " + KEY))
                .andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"merchantOrderId\":\"" + ORDER + "\",\"status\":\"PENDING\"}"));

        assertThat(client.requestRefund(ORDER))
                .isEqualTo(new PspRefundAcknowledgement(ORDER.toString(), "PENDING"));
    }

    @Test
    void acceptsAlreadyCompletedRefundAndClassifiesTimeoutAsRetryable() {
        server.expect(requestTo(REFUND_URL))
                .andRespond(withSuccess("{\"merchantOrderId\":\"" + ORDER + "\",\"status\":\"REFUNDED\"}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(REFUND_URL)).andRespond(withException(new SocketTimeoutException("Read timed out")));

        assertThat(client.requestRefund(ORDER).status()).isEqualTo("REFUNDED");
        assertThatThrownBy(() -> client.requestRefund(ORDER)).isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void rejectsRefundResponseForAnotherOrderOrUnsupportedStatus() {
        server.expect(requestTo(REFUND_URL))
                .andRespond(withSuccess("{\"merchantOrderId\":\"" + UUID.randomUUID()
                        + "\",\"status\":\"PENDING\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(REFUND_URL))
                .andRespond(withSuccess("{\"merchantOrderId\":\"" + ORDER + "\",\"status\":\"FAILED\"}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.requestRefund(ORDER)).isInstanceOf(InternalServerErrorException.class);
        assertThatThrownBy(() -> client.requestRefund(ORDER)).isInstanceOf(InternalServerErrorException.class);
    }

    @Test
    void parsesResponseIgnoringUnknownFields() {
        String body = response("PENDING", "300", "\"https://psp.example/pay/x\"")
                .replace("{", "{\"futureField\":{\"a\":1},");
        server.expect(requestTo(URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        PspTransaction transaction = client.initTransaction(ORDER, AMOUNT, CREATED_AT);

        assertThat(transaction.status()).isEqualTo(PspTransactionStatus.PENDING);
        assertThat(transaction.paymentUrl()).isEqualTo("https://psp.example/pay/x");
    }

    @Test
    void finalTransactionHasNoPaymentUrl() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess(response("SUCCESS", "300.00", "null"), MediaType.APPLICATION_JSON));

        assertThat(client.initTransaction(ORDER, AMOUNT, CREATED_AT))
                .isEqualTo(new PspTransaction("psp-1", PspTransactionStatus.SUCCESS, null));
    }

    @Test
    void timeoutIsServiceUnavailable() {
        server.expect(requestTo(URL)).andRespond(withException(new SocketTimeoutException("Read timed out")));

        assertThatThrownBy(() -> client.initTransaction(ORDER, AMOUNT, CREATED_AT))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining(ORDER.toString());
    }

    @Test
    void connectionErrorIsServiceUnavailable() {
        server.expect(requestTo(URL)).andRespond(withException(new ConnectException("Connection refused")));

        assertThatThrownBy(() -> client.initTransaction(ORDER, AMOUNT, CREATED_AT))
                .isInstanceOf(ServiceUnavailableException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {500, 502, 503, 504, 429})
    void serverErrorAndTooManyRequestsAreServiceUnavailable(int status) {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.valueOf(status)));

        assertThatThrownBy(() -> client.initTransaction(ORDER, AMOUNT, CREATED_AT))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining(String.valueOf(status));
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404, 409, 302, 202, 204})
    void otherStatusesAre500(int status) {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.valueOf(status))
                .header("Location", "http://evil.test/"));

        Throwable thrown = catchThrowable(() -> client.initTransaction(ORDER, AMOUNT, CREATED_AT));

        assertThat(thrown).isInstanceOf(InternalServerErrorException.class)
                .hasMessageContaining(String.valueOf(status))
                .hasMessageContaining(ORDER.toString());
        assertThat(thrown.getMessage()).doesNotContain(KEY);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"pspTransactionId\":\"psp-1\",\"merchantOrderId\":\"other\",\"status\":\"CREATED\",\"amount\":\"300.00\",\"currency\":\"RSD\",\"paymentUrl\":\"http://localhost:5173/pay/a\"}",
            "{\"pspTransactionId\":\"psp-1\",\"merchantOrderId\":\"" + "3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f" + "\",\"status\":\"CREATED\",\"amount\":\"301.00\",\"currency\":\"RSD\",\"paymentUrl\":\"http://localhost:5173/pay/a\"}",
            "{\"pspTransactionId\":\"psp-1\",\"merchantOrderId\":\"" + "3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f" + "\",\"status\":\"CREATED\",\"amount\":\"300.00\",\"currency\":\"EUR\",\"paymentUrl\":\"http://localhost:5173/pay/a\"}",
            "{\"pspTransactionId\":\"psp-1\",\"merchantOrderId\":\"" + "3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f" + "\",\"status\":\"CREATED\",\"amount\":\"300.00\",\"currency\":\"RSD\",\"paymentUrl\":\"javascript:alert(1)\"}",
            "{\"pspTransactionId\":\"psp-1\",\"merchantOrderId\":\"" + "3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f" + "\",\"status\":\"CREATED\",\"amount\":\"300.00\",\"currency\":\"RSD\",\"paymentUrl\":\"/pay/relative\"}",
            "{\"pspTransactionId\":\"psp-1\",\"merchantOrderId\":\"" + "3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f" + "\",\"status\":\"PENDING\",\"amount\":\"300.00\",\"currency\":\"RSD\",\"paymentUrl\":null}",
            "{\"pspTransactionId\":\"psp-1\",\"merchantOrderId\":\"" + "3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f" + "\",\"status\":\"REFUNDED\",\"amount\":\"300.00\",\"currency\":\"RSD\",\"paymentUrl\":null}",
            "{\"merchantOrderId\":\"" + "3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f" + "\",\"status\":\"CREATED\",\"amount\":\"300.00\",\"currency\":\"RSD\",\"paymentUrl\":\"http://localhost:5173/pay/a\"}",
            "{\"pspTransactionId\":\"psp-1\",\"merchantOrderId\":\"" + "3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f" + "\",\"status\":\"CREATED\",\"currency\":\"RSD\",\"paymentUrl\":\"http://localhost:5173/pay/a\"}",
            "not json",
            ""
    })
    void rejectsBrokenResponses(String body) {
        server.expect(requestTo(URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.initTransaction(ORDER, AMOUNT, CREATED_AT))
                .isInstanceOf(InternalServerErrorException.class)
                .hasMessageContaining(ORDER.toString());
    }

    @Test
    void missingApiKeyIs500WithoutHttpCall() {
        PspClient withoutKey = new PspClient(RestClient.builder(), "http://unused.test", "");

        assertThatThrownBy(() -> withoutKey.initTransaction(ORDER, AMOUNT, CREATED_AT))
                .isInstanceOf(InternalServerErrorException.class)
                .hasMessage("PSP_API_KEY is not set");
    }

    private static String response(String status, String amount, String paymentUrl) {
        return """
                {"pspTransactionId":"psp-1","merchantOrderId":"%s","status":"%s","amount":"%s","currency":"RSD",
                 "paymentUrl":%s,"expiresAt":"2027-01-18T16:45:00Z"}""".formatted(ORDER, status, amount, paymentUrl);
    }
}
