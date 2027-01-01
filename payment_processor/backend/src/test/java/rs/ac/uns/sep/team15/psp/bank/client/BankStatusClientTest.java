package rs.ac.uns.sep.team15.psp.bank.client;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import rs.ac.uns.sep.team15.psp.bank.config.BankProperties;
import rs.ac.uns.sep.team15.psp.common.security.HmacSigner;
import rs.ac.uns.sep.team15.psp.bank.model.BankPaymentStatus;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class BankStatusClientTest {
    @Test
    void signsRawStatusTargetAndReadsPersistedStatus() {
        Instant now = Instant.parse("2026-04-01T10:00:00Z");
        byte[] key = "status-test-key-is-only-fixture!".getBytes(StandardCharsets.UTF_8);
        HmacSigner signer = new HmacSigner();
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var settings = new BankProperties("http://bank.test", "test-merchant",
                Base64.getEncoder().encodeToString(key), "http://bank.test",
                true, Duration.ofSeconds(1), Duration.ofSeconds(1), Duration.ofMinutes(5));
        var client = new BankPaymentClient(builder.build(), settings, signer,
                JsonMapper.builder().build(), Clock.fixed(now, ZoneOffset.UTC));
        server.expect(request -> {
            var uri = request.getURI();
            assertThat(uri.getRawPath()).isEqualTo("/api/bank/payments/status");
            assertThat(uri.getQuery()).isEqualTo("merchantId=test-merchant&stan=STAN-1&pspTimestamp=" + now);
            var headers = request.getHeaders();
            String ts = Long.toString(now.getEpochSecond());
            assertThat(headers.getFirst("X-Timestamp")).isEqualTo(ts);
            assertThat(headers.getFirst("X-Merchant-Id")).isEqualTo("test-merchant");
            assertThat(headers.getFirst("X-Signature")).isEqualTo(
                    signer.sign(key, ts, "GET", uri.getRawPath() + "?" + uri.getRawQuery(), new byte[0]));
        }).andExpect(method(HttpMethod.GET)).andRespond(withSuccess("""
                {"merchantId":"test-merchant","stan":"STAN-1","pspTimestamp":"%s",
                 "status":"EXPIRED","persistedStatus":"CREATED","amount":"100.00","currency":"RSD"}
                """.formatted(now), MediaType.APPLICATION_JSON));

        assertThat(client.getStatus("STAN-1", now).orElseThrow().persistedStatus())
                .isEqualTo(BankPaymentStatus.CREATED);
        server.verify();
    }
}
