package rs.ac.uns.sep.team15.psp.bank.service;

import java.io.IOException;
import java.time.Clock;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;


import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.bank.config.BankProperties;
import rs.ac.uns.sep.team15.psp.common.security.HmacSigner;
import rs.ac.uns.sep.team15.psp.bank.dto.BankCallbackHeaders;
import rs.ac.uns.sep.team15.psp.bank.dto.BankCallbackPayload;
import rs.ac.uns.sep.team15.psp.bank.exception.BankCallbackException;
import rs.ac.uns.sep.team15.psp.bank.model.BankPaymentStatus;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Authenticates and parses a bank callback, then hands it to {@link BankCallbackProcessor}. */
@Service
@RequiredArgsConstructor
public class BankCallbackService {

    private static final int MAX_BODY_BYTES = 16 * 1024;

    private final BankProperties properties;
    private final HmacSigner signer;
    private final ObjectMapper objectMapper;
    private final BankCallbackProcessor processor;
    private final Clock clock;

    public void handle(BankCallbackHeaders headers, String rawPathAndQuery, byte[] body) {
        if (body.length > MAX_BODY_BYTES) {
            throw new BankCallbackException(HttpStatus.CONTENT_TOO_LARGE, "Request body too large");
        }
        // Order matters: authenticate first, parse only trusted bytes.
        authenticate(headers, rawPathAndQuery, body);
        BankCallbackPayload payload = parse(body);
        validate(payload, headers);
        processor.process(payload);
    }

    private void authenticate(BankCallbackHeaders h, String rawPathAndQuery, byte[] body) {
        if (isBlank(h.merchantId()) || isBlank(h.timestamp()) || isBlank(h.signature()) || isBlank(h.eventId())) {
            throw BankCallbackException.unauthorized();
        }

        long timestamp;
        try {
            timestamp = Long.parseLong(h.timestamp());
        } catch (NumberFormatException e) {
            throw BankCallbackException.unauthorized();
        }
        long skewSeconds = Math.abs(clock.instant().getEpochSecond() - timestamp);
        if (skewSeconds > properties.callbackTolerance().toSeconds()) {
            throw BankCallbackException.unauthorized();   // stale or replayed message
        }

        String expected = signer.sign(properties.hmacKeyBytes(), h.timestamp(), "POST", rawPathAndQuery, body);
        boolean signatureValid = signer.matches(expected, h.signature());
        boolean merchantValid = properties.merchantId().equals(h.merchantId());
        if (!signatureValid || !merchantValid) {
            throw BankCallbackException.unauthorized();
        }
    }

    private BankCallbackPayload parse(byte[] body) {
        try {
            return objectMapper.readValue(body, BankCallbackPayload.class);
        } catch (JacksonException e) {
            throw BankCallbackException.badRequest("Malformed callback body");
        }
    }

    private void validate(BankCallbackPayload p, BankCallbackHeaders h) {
        if (p.eventId() == null || p.merchantId() == null || p.stan() == null || p.pspTimestamp() == null
                || p.status() == null || p.amount() == null || p.currency() == null) {
            throw BankCallbackException.badRequest("Missing required fields");
        }
        if (!p.eventId().equals(h.eventId())) {
            throw BankCallbackException.badRequest("eventId does not match X-Event-Id");
        }
        if (!properties.merchantId().equals(p.merchantId())) {
            throw BankCallbackException.badRequest("Unknown merchantId");
        }
        if ((p.status() == BankPaymentStatus.RESERVED || p.status() == BankPaymentStatus.REVERSED)
                && isBlank(p.globalTransactionId())) {
            throw BankCallbackException.badRequest("globalTransactionId is required for this status");
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}