package rs.ac.uns.sep.team15.bank.payment.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import rs.ac.uns.sep.team15.bank.auth.model.PspPrincipal;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentRequest;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentResponse;
import rs.ac.uns.sep.team15.bank.payment.dto.InitResult;
import rs.ac.uns.sep.team15.bank.payment.dto.PaymentStatusResponse;
import rs.ac.uns.sep.team15.bank.payment.dto.ReversalRequest;
import rs.ac.uns.sep.team15.bank.payment.service.PaymentInitService;
import rs.ac.uns.sep.team15.bank.payment.service.PaymentReversalService;
import rs.ac.uns.sep.team15.bank.payment.service.PaymentStatusService;

@RestController
@RequestMapping("/api/bank/payments")
public class PaymentController {

    private final PaymentInitService initService;
    private final PaymentStatusService statusService;
    private final PaymentReversalService reversalService;

    public PaymentController(PaymentInitService initService, PaymentStatusService statusService,
                             PaymentReversalService reversalService) {
        this.initService = initService;
        this.statusService = statusService;
        this.reversalService = reversalService;
    }

    @PostMapping
    public ResponseEntity<InitPaymentResponse> initialize(@AuthenticationPrincipal PspPrincipal principal,
                                                          @Valid @RequestBody InitPaymentRequest request) {
        InitResult result = initService.initialize(principal, request);
        return ResponseEntity
                .status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .cacheControl(CacheControl.noStore())
                .body(result.response());
    }

    @GetMapping("/status")
    public ResponseEntity<PaymentStatusResponse> status(@AuthenticationPrincipal PspPrincipal principal,
                                                        @RequestParam String merchantId,
                                                        @RequestParam String stan,
                                                        @RequestParam String pspTimestamp) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(statusService.status(principal, merchantId, stan, pspTimestamp));
    }

    @PostMapping("/{globalTransactionId}/reversal")
    public ResponseEntity<PaymentStatusResponse> reverse(@AuthenticationPrincipal PspPrincipal principal,
                                                         @PathVariable String globalTransactionId,
                                                         @RequestBody(required = false) ReversalRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(reversalService.reverse(principal, globalTransactionId, request));
    }
}