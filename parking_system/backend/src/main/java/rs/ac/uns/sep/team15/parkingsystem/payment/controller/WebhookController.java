package rs.ac.uns.sep.team15.parkingsystem.payment.controller;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.parkingsystem.payment.service.WebhookService;
import rs.ac.uns.sep.team15.parkingsystem.payment.service.WebhookSignatureVerifier;

/** PSP → parking payment status (contract: docs/api/psp-parking.md). Authenticated by HMAC, not by a session. */
@RestController
@RequiredArgsConstructor
public class WebhookController {

    public static final String PATH = "/api/payments/webhook";
    // Hardening: the body is read before it is authenticated.
    static final int MAX_BODY_BYTES = 16 * 1024;

    private final WebhookSignatureVerifier verifier;
    private final WebhookService webhookService;
    private final Clock clock;

    /** Raw bytes, not {@code @RequestBody}: the signature covers the exact body. */
    @PostMapping(PATH)
    ResponseEntity<Void> receive(HttpServletRequest request,
                                 @RequestHeader(name = "X-Event-Id", required = false) String eventId,
                                 @RequestHeader(name = "X-Timestamp", required = false) String timestamp,
                                 @RequestHeader(name = "X-Signature", required = false) String signature)
            throws IOException {
        Instant receivedAt = Instant.now(clock);
        byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) {
            throw new BadRequestException("Webhook body is too large");
        }
        String query = request.getQueryString();
        String target = query == null ? request.getRequestURI() : request.getRequestURI() + "?" + query;
        verifier.verify(eventId, timestamp, signature, target, body);
        webhookService.handle(eventId, body, receivedAt);
        return ResponseEntity.ok().build();
    }
}
