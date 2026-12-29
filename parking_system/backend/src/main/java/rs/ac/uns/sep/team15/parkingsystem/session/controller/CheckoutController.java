package rs.ac.uns.sep.team15.parkingsystem.session.controller;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.auth.AuthenticatedUser;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.CheckoutRequest;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.CheckoutResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.ExtensionQuoteRequest;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.ExtensionRequest;
import rs.ac.uns.sep.team15.parkingsystem.session.service.CheckoutService;
import rs.ac.uns.sep.team15.parkingsystem.zone.dto.QuoteResponse;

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

    @PostMapping("/{id}/extensions")
    CheckoutResponse extend(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                            @Valid @RequestBody ExtensionRequest request) {
        return checkoutService.extend(user.id(), id, request);
    }

    @PostMapping("/{id}/extension-quotes")
    QuoteResponse extensionQuote(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                 @Valid @RequestBody ExtensionQuoteRequest request) {
        return checkoutService.extensionQuote(user.id(), id, request);
    }
}
