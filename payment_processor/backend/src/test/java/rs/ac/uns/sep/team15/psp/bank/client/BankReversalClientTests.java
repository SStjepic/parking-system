package rs.ac.uns.sep.team15.psp.bank.client;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import rs.ac.uns.sep.team15.psp.bank.config.BankProperties;
import rs.ac.uns.sep.team15.psp.common.security.HmacSigner;
import rs.ac.uns.sep.team15.psp.bank.exception.BankRejectedException;
import rs.ac.uns.sep.team15.psp.bank.exception.BankUnavailableException;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;

class BankReversalClientTests {

    private static final Instant NOW = Instant.parse("2027-01-18T16:30:00Z");
    private static final String PATH = "/api/bank/payments/GTX-123/reversal";
    private static final String BODY = "{\"reason\":\"PARKING_REFUND\"}";
    private static final String HMAC_KEY = "0123456789abcdef0123456789abcdef";
    private static final String ENCODED_HMAC_KEY = Base64.getEncoder()
            .encodeToString(HMAC_KEY.getBytes(StandardCharsets.UTF_8));

    @Test
    void signsAndValidatesExistingBankReversalEndpoint() {
        HmacSigner signer = new HmacSigner();
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        BankPaymentClient client = client(builder.build(), signer);
        String timestamp = String.valueOf(NOW.getEpochSecond());
        String signature = signer.sign(HMAC_KEY, timestamp, "POST", PATH, BODY.getBytes(StandardCharsets.UTF_8));
        server.expect(requestTo("http://bank.example" + PATH))
                .andExpect(method(POST))
                .andExpect(header("X-Merchant-Id", "bank-merchant"))
                .andExpect(header("X-Timestamp", timestamp))
                .andExpect(header("X-Signature", signature))
                .andExpect(content().json(BODY))
                .andRespond(withSuccess("{\"merchantId\":\"bank-merchant\",\"status\":\"REVERSED\","
                        + "\"globalTransactionId\":\"GTX-123\",\"amount\":\"70.00\",\"currency\":\"RSD\"}",
                        MediaType.APPLICATION_JSON));

        client.reversePayment("GTX-123", new BigDecimal("70.00"), "RSD");

        server.verify();
    }

    @Test
    void retriesUnknownBankOutcomeButDoesNotRetryDefinitiveRejection() {
        RestClient.Builder unavailableBuilder = RestClient.builder();
        MockRestServiceServer unavailable = MockRestServiceServer.bindTo(unavailableBuilder).build();
        BankPaymentClient unavailableClient = client(unavailableBuilder.build(), new HmacSigner());
        unavailable.expect(requestTo("http://bank.example" + PATH))
                .andRespond(withStatus(SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> unavailableClient.reversePayment("GTX-123", BigDecimal.TEN, "RSD"))
                .isInstanceOf(BankUnavailableException.class);

        RestClient.Builder rejectedBuilder = RestClient.builder();
        MockRestServiceServer rejected = MockRestServiceServer.bindTo(rejectedBuilder).build();
        BankPaymentClient rejectedClient = client(rejectedBuilder.build(), new HmacSigner());
        rejected.expect(requestTo("http://bank.example" + PATH))
                .andRespond(withStatus(CONFLICT));
        assertThatThrownBy(() -> rejectedClient.reversePayment("GTX-123", BigDecimal.TEN, "RSD"))
                .isInstanceOf(BankRejectedException.class);
    }

    private static BankPaymentClient client(RestClient restClient, HmacSigner signer) {
        BankProperties properties = new BankProperties("http://bank.example", "bank-merchant", ENCODED_HMAC_KEY,
                "http://bank.example", true, Duration.ofSeconds(2), Duration.ofSeconds(5), Duration.ofMinutes(5));
        return new BankPaymentClient(restClient, properties, signer, JsonMapper.builder().build(),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }
}