package rs.ac.uns.sep.team15.psp.transactions.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import rs.ac.uns.sep.team15.psp.transactions.dto.MerchantTransactionStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.config.MerchantPrincipal;
import rs.ac.uns.sep.team15.psp.transactions.dto.InitTransactionRequest;
import rs.ac.uns.sep.team15.psp.transactions.dto.InitTransactionResponse;
import rs.ac.uns.sep.team15.psp.transactions.service.InitTransactionOutcome;
import rs.ac.uns.sep.team15.psp.transactions.service.MerchantTransactionService;

/** Server-to-server endpoint called by merchants (parking). Authenticated by API key. */
@RestController
@RequestMapping("/api/merchant/transactions")
@RequiredArgsConstructor
public class MerchantTransactionController {

    private final MerchantTransactionService service;

    @GetMapping("/{merchantOrderId}")
    public ResponseEntity<MerchantTransactionStatus> status(@PathVariable String merchantOrderId,
            @AuthenticationPrincipal MerchantPrincipal principal) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.status(principal.merchantId(), merchantOrderId));
    }

    @PostMapping
    public ResponseEntity<InitTransactionResponse> initTransaction(
            @Valid @RequestBody InitTransactionRequest request,
            @AuthenticationPrincipal MerchantPrincipal principal) {

        InitTransactionOutcome outcome = service.initTransaction(principal.merchantId(), request);
        HttpStatus status = outcome.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(outcome.response());
    }
}