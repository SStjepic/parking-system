package rs.ac.uns.sep.team15.psp.transactions.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.transactions.dto.SelectMethodRequest;
import rs.ac.uns.sep.team15.psp.transactions.dto.PaymentPageResponse;
import rs.ac.uns.sep.team15.psp.transactions.dto.PaymentStatusResponse;
import rs.ac.uns.sep.team15.psp.transactions.dto.SelectMethodResponse;
import rs.ac.uns.sep.team15.psp.transactions.service.PaymentPageService;
import rs.ac.uns.sep.team15.psp.paypal.dto.PayPalActionRequest;
import rs.ac.uns.sep.team15.psp.paypal.service.PayPalPaymentService;

/** Public endpoints for the buyer's payment page. The unguessable token is the only credential. */
@RestController
@RequestMapping("/api/pay/{token}")
@RequiredArgsConstructor
public class PublicPaymentController {

    private final PaymentPageService service;
    private final PayPalPaymentService payPalPaymentService;

    @GetMapping
    public PaymentPageResponse getPage(@PathVariable String token) {
        return service.getPage(token);
    }

    @PostMapping("/select-method")
    public SelectMethodResponse selectMethod(@PathVariable String token,
                                             @Valid @RequestBody SelectMethodRequest request) {
        return service.selectMethod(token, request.method());
    }

    @GetMapping("/status")
    public PaymentStatusResponse getStatus(@PathVariable String token) {
        return service.getStatus(token);
    }

    @PostMapping("/paypal/return")
    public PaymentStatusResponse paypalReturn(@PathVariable String token,
                                               @Valid @RequestBody PayPalActionRequest request) {
        payPalPaymentService.capture(token, request.orderId());
        return service.getStatus(token);
    }

    @PostMapping("/paypal/cancel")
    public PaymentStatusResponse paypalCancel(@PathVariable String token,
                                               @Valid @RequestBody PayPalActionRequest request) {
        payPalPaymentService.cancel(token, request.orderId());
        return service.getStatus(token);
    }
}