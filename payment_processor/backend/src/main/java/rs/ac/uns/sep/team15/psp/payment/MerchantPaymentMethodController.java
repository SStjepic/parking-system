package rs.ac.uns.sep.team15.psp.payment;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import rs.ac.uns.sep.team15.psp.auth.AuthenticatedUser;
import rs.ac.uns.sep.team15.psp.payment.dto.ConfigurePaymentMethodRequest;
import rs.ac.uns.sep.team15.psp.payment.dto.PaymentMethodResponse;
import rs.ac.uns.sep.team15.psp.payment.dto.SetMethodStatusRequest;

import java.util.List;

@RestController
@RequestMapping("/api/merchant/payment-methods")
@PreAuthorize("hasRole('MERCHANT')")
@RequiredArgsConstructor
public class MerchantPaymentMethodController {

    private final PaymentMethodService service;

    @GetMapping
    public List<PaymentMethodResponse> list(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.list(user.email());
    }

    @PutMapping("/{code}/config")
    public PaymentMethodResponse configure(@PathVariable PaymentMethodCode code,
                                       @Valid @RequestBody ConfigurePaymentMethodRequest request,
                                       @AuthenticationPrincipal AuthenticatedUser user,
                                       HttpServletRequest httpRequest) {
        return service.configure(user.email(), code, request.config(), request.activate(),
                httpRequest.getRemoteAddr());
    }

    @PutMapping("/{code}/status")
    public PaymentMethodResponse setStatus(@PathVariable PaymentMethodCode code,
                                       @RequestBody SetMethodStatusRequest request,
                                       @AuthenticationPrincipal AuthenticatedUser user,
                                       HttpServletRequest httpRequest) {
        return service.setActive(user.email(), code, request.active(), httpRequest.getRemoteAddr());
    }
}
