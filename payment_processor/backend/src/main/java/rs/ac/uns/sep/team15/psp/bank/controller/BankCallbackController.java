package rs.ac.uns.sep.team15.psp.bank.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.bank.dto.BankCallbackHeaders;
import rs.ac.uns.sep.team15.psp.bank.service.BankCallbackService;

/**
 * Receives payment status callbacks from the bank (Bank -> PSP contract).
 * The body is taken as raw bytes because the HMAC is computed over the exact bytes the bank sent.
 */
@RestController
@RequestMapping("/api/bank/callback")
@RequiredArgsConstructor
public class BankCallbackController {

    private final BankCallbackService service;

    @PostMapping
    public ResponseEntity<Void> receive(
            @RequestHeader(value = "X-Merchant-Id", required = false) String merchantId,
            @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestHeader(value = "X-Event-Id", required = false) String eventId,
            HttpServletRequest request,
            @RequestBody byte[] body) {

        // Raw (not decoded) path and query, exactly as signed by the bank.
        String rawPathAndQuery = request.getRequestURI()
                + (request.getQueryString() == null ? "" : "?" + request.getQueryString());

        service.handle(new BankCallbackHeaders(merchantId, timestamp, signature, eventId), rawPathAndQuery, body);
        return ResponseEntity.ok().build();   // any 2xx tells the bank to stop retrying
    }
}