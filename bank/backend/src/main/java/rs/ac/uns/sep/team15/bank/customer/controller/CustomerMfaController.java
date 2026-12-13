package rs.ac.uns.sep.team15.bank.customer.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import rs.ac.uns.sep.team15.bank.customer.dto.CustomerMfaCodeRequest;
import rs.ac.uns.sep.team15.bank.customer.dto.CustomerMfaSetupResponse;
import rs.ac.uns.sep.team15.bank.customer.dto.CustomerTokenResponse;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerPrincipal;
import rs.ac.uns.sep.team15.bank.customer.service.CustomerMfaService;

@RestController
@RequestMapping("/api/customer/auth/mfa")
public class CustomerMfaController {

    private final CustomerMfaService mfa;

    public CustomerMfaController(CustomerMfaService mfa) {
        this.mfa = mfa;
    }

    @PostMapping("/setup")
    public ResponseEntity<CustomerMfaSetupResponse> setup(@AuthenticationPrincipal CustomerPrincipal principal) {
        return noStore(mfa.setup(principal));
    }

    @PostMapping("/confirm")
    public ResponseEntity<CustomerTokenResponse> confirm(@AuthenticationPrincipal CustomerPrincipal principal,
                                                         @Valid @RequestBody CustomerMfaCodeRequest request) {
        return noStore(CustomerTokenResponse.of(mfa.confirm(principal, request.code())));
    }

    @PostMapping("/verify")
    public ResponseEntity<CustomerTokenResponse> verify(@AuthenticationPrincipal CustomerPrincipal principal,
                                                        @Valid @RequestBody CustomerMfaCodeRequest request) {
        return noStore(CustomerTokenResponse.of(mfa.verify(principal, request.code())));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}