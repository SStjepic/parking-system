package rs.ac.uns.sep.team15.bank.payment;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import rs.ac.uns.sep.team15.bank.auth.PspPrincipal;

@RestController
@RequestMapping("/api/bank/payments")
public class PaymentController {

    private final PaymentInitService initService;

    public PaymentController(PaymentInitService initService) {
        this.initService = initService;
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
}