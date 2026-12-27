package rs.ac.uns.sep.team15.psp.config;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.integration.CredentialGenerator;
import rs.ac.uns.sep.team15.psp.integration.MerchantIntegration;
import rs.ac.uns.sep.team15.psp.integration.MerchantIntegrationRepository;
import rs.ac.uns.sep.team15.psp.merchant.Merchant;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.merchant.MerchantStatus;

/**
 * Authenticates a merchant by "Authorization: Bearer <apiKey>".
 * The key is hashed and looked up by hash; the key itself identifies the merchant.
 *
 * Deliberately NOT a Spring bean: a bean of type Filter would be registered by Spring Boot
 * for every URL. It is created in {@link ApiSecurityConfig} and attached to one chain only.
 */
@Slf4j
@RequiredArgsConstructor
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final int MAX_API_KEY_LENGTH = 256;
    private static final Duration LAST_USED_RESOLUTION = Duration.ofMinutes(1);

    // Same message for every 401, so a caller cannot tell "unknown" from "regenerated" keys.
    private static final String UNAUTHORIZED_MESSAGE = "Invalid or missing API key";
    private static final String FORBIDDEN_MESSAGE = "Client is not active";

    private final CredentialGenerator credentialGenerator;
    private final MerchantIntegrationRepository integrationRepository;
    private final MerchantRepository merchantRepository;
    private final Clock clock;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String apiKey = extractBearerToken(request);
        if (apiKey == null) {
            ApiErrorWriter.write(response, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_MESSAGE);
            return;
        }

        Optional<MerchantIntegration> integration =
                integrationRepository.findByApiKeyHash(credentialGenerator.sha256Hex(apiKey));
        Optional<Merchant> merchant =
                integration.flatMap(i -> merchantRepository.findById(i.getMerchantId()));

        if (merchant.isEmpty()) {
            ApiErrorWriter.write(response, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_MESSAGE);
            return;
        }
        if (merchant.get().getStatus() != MerchantStatus.ACTIVE) {
            ApiErrorWriter.write(response, HttpStatus.FORBIDDEN, FORBIDDEN_MESSAGE);
            return;
        }

        touchLastUsed(integration.get());
        authenticate(merchant.get());
        chain.doFilter(request, response);
    }

    private String extractBearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return null;
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        return token.isEmpty() || token.length() > MAX_API_KEY_LENGTH ? null : token;
    }

    /** Best effort and throttled: a failure here must never reject a valid request. */
    private void touchLastUsed(MerchantIntegration integration) {
        Instant now = clock.instant();
        Instant threshold = now.minus(LAST_USED_RESOLUTION);
        Instant lastUsed = integration.getApiKeyLastUsedAt();
        if (lastUsed != null && lastUsed.isAfter(threshold)) {
            return;
        }
        try {
            integrationRepository.touchApiKeyLastUsed(integration.getMerchantId(), now, threshold);
        } catch (RuntimeException e) {
            log.warn("Could not update API key last-used time for merchant {}", integration.getMerchantId(), e);
        }
    }

    private void authenticate(Merchant merchant) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new ApiKeyAuthentication(new MerchantPrincipal(merchant.getId())));
        SecurityContextHolder.setContext(context);
    }
}