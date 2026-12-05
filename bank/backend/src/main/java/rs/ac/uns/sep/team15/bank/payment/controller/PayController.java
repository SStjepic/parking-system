package rs.ac.uns.sep.team15.bank.payment.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import rs.ac.uns.sep.team15.bank.card.validation.CardInput;
import rs.ac.uns.sep.team15.bank.payment.dto.CardPaymentResult;
import rs.ac.uns.sep.team15.bank.payment.dto.PaymentFormView;
import rs.ac.uns.sep.team15.bank.payment.service.CardPaymentService;

@RestController
@RequestMapping("/api/bank/pay")
public class PayController {

    private final CardPaymentService service;

    public PayController(CardPaymentService service) {
        this.service = service;
    }

    @GetMapping("/{paymentId}")
    public ResponseEntity<PaymentFormView> form(@PathVariable String paymentId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.describe(paymentId));
    }

    @PostMapping("/{paymentId}/card")
    public ResponseEntity<CardPaymentResult> pay(@PathVariable String paymentId, @RequestBody CardInput input) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.pay(paymentId, input));
    }
}