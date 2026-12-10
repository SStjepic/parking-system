package rs.ac.uns.sep.team15.bank.customer.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import rs.ac.uns.sep.team15.bank.customer.dto.CustomerLoginRequest;
import rs.ac.uns.sep.team15.bank.customer.dto.CustomerPasswordChangeRequest;
import rs.ac.uns.sep.team15.bank.customer.dto.CustomerTokenResponse;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerPrincipal;
import rs.ac.uns.sep.team15.bank.customer.service.CustomerAuthService;

@RestController
@RequestMapping("/api/customer/auth")
public class CustomerAuthController {

    private final CustomerAuthService auth;

    public CustomerAuthController(CustomerAuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/login")
    public ResponseEntity<CustomerTokenResponse> login(@Valid @RequestBody CustomerLoginRequest request) {
        return noStore(CustomerTokenResponse.of(auth.login(request.email(), request.password())));
    }

    @PostMapping("/password")
    public ResponseEntity<CustomerTokenResponse> changePassword(
            @AuthenticationPrincipal CustomerPrincipal principal,
            @Valid @RequestBody CustomerPasswordChangeRequest request) {
        return noStore(CustomerTokenResponse.of(
                auth.changePassword(principal, request.currentPassword(), request.newPassword())));
    }

    private static ResponseEntity<CustomerTokenResponse> noStore(CustomerTokenResponse body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}