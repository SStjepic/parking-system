package rs.ac.uns.sep.team15.psp.integration;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.auth.AuthenticatedUser;
import rs.ac.uns.sep.team15.psp.integration.dto.GeneratedApiKeyResponse;
import rs.ac.uns.sep.team15.psp.integration.dto.GeneratedWebhookSecretResponse;
import rs.ac.uns.sep.team15.psp.integration.dto.IntegrationResponse;
import rs.ac.uns.sep.team15.psp.integration.dto.UpdateUrlsRequest;

@RestController
@RequestMapping("/api/merchant/integration")
@PreAuthorize("hasRole('MERCHANT')")
@RequiredArgsConstructor
public class MerchantIntegrationController {

    private final MerchantIntegrationService service;

    @GetMapping
    public IntegrationResponse get(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.getView(user.email());
    }

    @PutMapping("/urls")
    public IntegrationResponse updateUrls(@RequestBody UpdateUrlsRequest request, @AuthenticationPrincipal AuthenticatedUser user) {
        return service.updateUrls(user.email(), request);
    }

    @PostMapping("/api-key/regenerate")
    public ResponseEntity<GeneratedApiKeyResponse> regenerateApiKey(@AuthenticationPrincipal AuthenticatedUser user) {
        return noStore(service.regenerateApiKey(user.email()));
    }

    @PostMapping("/webhook-secret/regenerate")
    public ResponseEntity<GeneratedWebhookSecretResponse> regenerateWebhookSecret(@AuthenticationPrincipal AuthenticatedUser user) {
        return noStore(service.regenerateWebhookSecret(user.email()));
    }

    // answer with secret must not be cached in browser and proxy
    private <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}