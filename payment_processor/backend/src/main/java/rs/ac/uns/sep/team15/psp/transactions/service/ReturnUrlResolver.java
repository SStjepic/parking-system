package rs.ac.uns.sep.team15.psp.transactions.service;

import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.integration.MerchantIntegration;
import rs.ac.uns.sep.team15.psp.integration.MerchantIntegrationRepository;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;

/**
 * Builds the merchant return URL for a final status. The base URLs come only from the
 * merchant's stored configuration, never from a request (no open redirects).
 */
@Component
@RequiredArgsConstructor
public class ReturnUrlResolver {

    private final MerchantIntegrationRepository integrationRepository;

    /** Returns null if the merchant has no matching URL configured. */
    public String resolve(PspTransaction transaction, TransactionStatus status) {
        return integrationRepository.findById(transaction.getMerchantId())
                .map(integration -> urlFor(integration, status))
                .map(base -> UriComponentsBuilder.fromUriString(base)
                        .queryParam("merchantOrderId", transaction.getMerchantOrderId())
                        .build()
                        .toUriString())
                .orElse(null);
    }

    private String urlFor(MerchantIntegration integration, TransactionStatus status) {
        return switch (status) {
            case SUCCESS -> integration.getSuccessUrl();
            case FAILED -> integration.getFailedUrl();
            case ERROR, EXPIRED -> integration.getErrorUrl();
            default -> null;
        };
    }
}