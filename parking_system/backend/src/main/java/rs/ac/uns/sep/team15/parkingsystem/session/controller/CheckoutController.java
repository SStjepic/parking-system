package rs.ac.uns.sep.team15.parkingsystem.session.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.auth.AuthenticatedUser;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.CheckoutRequest;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.CheckoutResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.service.CheckoutService;

@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class CheckoutController {

    private final CheckoutService checkoutService;

    /** 200 for new and repeated requests alike (same idempotency key → same order). */
    @PostMapping
    CheckoutResponse checkout(@AuthenticationPrincipal AuthenticatedUser user,
                              @Valid @RequestBody CheckoutRequest request) {
        return checkoutService.checkout(user.id(), request);
    }
}
