package rs.ac.uns.sep.team15.psp.bank.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import rs.ac.uns.sep.team15.psp.bank.config.BankProperties;
import rs.ac.uns.sep.team15.psp.common.security.HmacSigner;
import rs.ac.uns.sep.team15.psp.bank.dto.BankCallbackHeaders;
import rs.ac.uns.sep.team15.psp.bank.dto.BankCallbackPayload;
import rs.ac.uns.sep.team15.psp.bank.exception.BankCallbackException;
import rs.ac.uns.sep.team15.psp.bank.model.BankPaymentStatus;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BankCallbackServiceTests {

    private static final Instant NOW = Instant.parse("2026-04-01T10:00:00Z");
    private static final String PATH = "/api/bank/callback?source=bank";
    private static final String EVENT_ID = "event-123";
    private static final String HMAC_KEY = "0123456789abcdef0123456789abcdef";
    private static final String ENCODED_HMAC_KEY = Base64.getEncoder()
            .encodeToString(HMAC_KEY.getBytes(StandardCharsets.UTF_8));
    private static final byte[] BODY = "trusted callback bytes".getBytes(StandardCharsets.UTF_8);

    @Test
    void authenticatesAndValidatesBeforeProcessingCallback() {
        Fixture fixture = new Fixture();
        BankCallbackPayload payload = new BankCallbackPayload(EVENT_ID, "bank-merchant", "stan",
                NOW.minusSeconds(1), BankPaymentStatus.RESERVED, "bank-reference", NOW,
                java.math.BigDecimal.TEN, "USD", null, null);
        when(fixture.mapper.readValue(BODY, BankCallbackPayload.class)).thenReturn(payload);

        fixture.service.handle(fixture.headers("bank-merchant", EVENT_ID, NOW), PATH, BODY);

        verify(fixture.processor).process(payload);
    }

    @Test
    void rejectsInvalidSignatureWithoutParsingOrProcessingBody() {
        Fixture fixture = new Fixture();
        BankCallbackHeaders headers = new BankCallbackHeaders("bank-merchant", Long.toString(NOW.getEpochSecond()),
                "not-a-valid-signature", EVENT_ID);

        assertThatThrownBy(() -> fixture.service.handle(headers, PATH, BODY))
                .isInstanceOfSatisfying(BankCallbackException.class,
                        error -> org.assertj.core.api.Assertions.assertThat(error.getStatus())
                                .isEqualTo(HttpStatus.UNAUTHORIZED));

        verify(fixture.mapper, never()).readValue(any(byte[].class), eq(BankCallbackPayload.class));
        verify(fixture.processor, never()).process(any());
    }

    @Test
    void rejectsStaleTimestampBeforeParsingBody() {
        Fixture fixture = new Fixture();
        BankCallbackHeaders headers = fixture.headers("bank-merchant", EVENT_ID, NOW.minusSeconds(301));

        assertThatThrownBy(() -> fixture.service.handle(headers, PATH, BODY))
                .isInstanceOf(BankCallbackException.class);

        verify(fixture.mapper, never()).readValue(any(byte[].class), eq(BankCallbackPayload.class));
    }

    @Test
    void rejectsOversizedBodyBeforeAuthentication() {
        Fixture fixture = new Fixture();
        byte[] body = new byte[16 * 1024 + 1];

        assertThatThrownBy(() -> fixture.service.handle(
                new BankCallbackHeaders(null, null, null, null), PATH, body))
                .isInstanceOfSatisfying(BankCallbackException.class,
                        error -> org.assertj.core.api.Assertions.assertThat(error.getStatus())
                                .isEqualTo(HttpStatus.CONTENT_TOO_LARGE));

        verify(fixture.processor, never()).process(any());
    }

    @Test
    void rejectsPayloadWithEventIdDifferentFromAuthenticatedHeader() {
        Fixture fixture = new Fixture();
        BankCallbackPayload payload = new BankCallbackPayload("different-event", "bank-merchant", "stan",
                NOW, BankPaymentStatus.FAILED, null, null, java.math.BigDecimal.TEN, "USD", null, null);
        when(fixture.mapper.readValue(BODY, BankCallbackPayload.class)).thenReturn(payload);

        assertThatThrownBy(() -> fixture.service.handle(fixture.headers("bank-merchant", EVENT_ID, NOW), PATH, BODY))
                .isInstanceOfSatisfying(BankCallbackException.class,
                        error -> org.assertj.core.api.Assertions.assertThat(error.getStatus())
                                .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(fixture.processor, never()).process(any());
    }

    private static final class Fixture {
        private final BankProperties properties = new BankProperties("https://bank.example", "bank-merchant",
                ENCODED_HMAC_KEY, "https://psp.example", false, Duration.ofSeconds(2), Duration.ofSeconds(5),
                Duration.ofMinutes(5));
        private final HmacSigner signer = new HmacSigner();
        private final ObjectMapper mapper = mock(ObjectMapper.class);
        private final BankCallbackProcessor processor = mock(BankCallbackProcessor.class);
        private final BankCallbackService service = new BankCallbackService(properties, signer, mapper, processor,
                Clock.fixed(NOW, ZoneOffset.UTC));

        private BankCallbackHeaders headers(String merchantId, String eventId, Instant timestamp) {
            String timestampHeader = Long.toString(timestamp.getEpochSecond());
            String signature = signer.sign(properties.hmacKeyBytes(), timestampHeader, "POST", PATH, BODY);
            return new BankCallbackHeaders(merchantId, timestampHeader, signature, eventId);
        }
    }
}