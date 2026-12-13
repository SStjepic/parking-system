package rs.ac.uns.sep.team15.bank.customer.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import rs.ac.uns.sep.team15.bank.customer.dto.CustomerAccountView;
import rs.ac.uns.sep.team15.bank.customer.dto.CustomerCardView;
import rs.ac.uns.sep.team15.bank.customer.dto.CustomerProfile;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerPrincipal;
import rs.ac.uns.sep.team15.bank.customer.service.CustomerSelfService;

@RestController
@RequestMapping("/api/customer")
public class CustomerSelfServiceController {

    private final CustomerSelfService self;

    public CustomerSelfServiceController(CustomerSelfService self) {
        this.self = self;
    }

    @GetMapping("/me")
    public ResponseEntity<CustomerProfile> profile(@AuthenticationPrincipal CustomerPrincipal principal) {
        return noStore(self.profile(principal));
    }

    @GetMapping("/accounts")
    public ResponseEntity<List<CustomerAccountView>> accounts(@AuthenticationPrincipal CustomerPrincipal principal) {
        return noStore(self.accounts(principal));
    }

    @GetMapping("/accounts/{accountId}/cards")
    public ResponseEntity<List<CustomerCardView>> cards(@AuthenticationPrincipal CustomerPrincipal principal,
                                                        @PathVariable UUID accountId) {
        return noStore(self.cards(principal, accountId));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}