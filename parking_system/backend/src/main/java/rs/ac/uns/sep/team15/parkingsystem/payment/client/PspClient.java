package rs.ac.uns.sep.team15.parkingsystem.payment.client;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;

import rs.ac.uns.sep.team15.parkingsystem.payment.dto.PspStatusResponse;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.InternalServerErrorException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.ServiceUnavailableException;
import rs.ac.uns.sep.team15.parkingsystem.payment.dto.PspInitRequest;
import rs.ac.uns.sep.team15.parkingsystem.payment.dto.PspInitResponse;
import rs.ac.uns.sep.team15.parkingsystem.payment.dto.PspRefundAcknowledgement;

/**
 * Parking → PSP (docs/api/parking-psp.md). Never logs or puts into a message the API key, the header or a body.
 * Timeouts and redirects are the {@code spring.http.clients.*} properties.
 */
@Component
public class PspClient {

    private final RestClient restClient;
    private final String apiKey;

    public PspClient(RestClient.Builder builder, @Value("${psp.base-url}") String baseUrl,
                     @Value("${psp.api-key:}") String apiKey) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.apiKey = apiKey;
    }

    /**
     * Idempotent on {@code merchantOrderId}: a retry must send the same amount and timestamp.
     *
     * @throws ServiceUnavailableException the outcome is unknown (timeout, connection error, 5xx, 429)
     * @throws InternalServerErrorException misconfiguration or a response that breaks the contract
     */
    public PspTransaction initTransaction(UUID merchantOrderId, Money amount, Instant merchantTimestamp) {
        if (apiKey.isBlank()) {
            throw new InternalServerErrorException("PSP_API_KEY is not set");
        }
        String orderId = merchantOrderId.toString();
        PspInitRequest request = new PspInitRequest(orderId, amount.amount(), amount.currency(), merchantTimestamp);
        PspInitResponse response;
        try {
            response = restClient.post()
                    .uri("/api/merchant/transactions")
                    .headers(headers -> headers.setBearerAuth(apiKey))
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .exchange((req, res) -> {
                        int status = res.getStatusCode().value();
                        if (status == 200 || status == 201) {
                            return res.bodyTo(PspInitResponse.class);
                        }
                        if (status >= 500 || status == 429) {
                            throw new ServiceUnavailableException("PSP answered " + status + " for order " + orderId);
                        }
                        throw new InternalServerErrorException("PSP answered " + status + " for order " + orderId);
                    });
        } catch (ResourceAccessException e) {
            throw new ServiceUnavailableException("PSP unreachable for order " + orderId + ": " + e.getMessage(), e);
        } catch (RestClientException e) {
            throw new InternalServerErrorException("Unreadable PSP response for order " + orderId, e);
        }
        return check(response, orderId, amount);
    }

    public Optional<PspStatusResponse> status(UUID merchantOrderId) {
        if (apiKey.isBlank()) {
            throw new InternalServerErrorException("PSP_API_KEY is not set");
        }
        try {
            PspStatusResponse response = restClient.get()
                    .uri("/api/merchant/transactions/{id}", merchantOrderId)
                    .headers(headers -> headers.setBearerAuth(apiKey))
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((req, res) -> {
                        int status = res.getStatusCode().value();
                        if (status == 404) return null;
                        if (status != 200) {
                            throw new ServiceUnavailableException("PSP status answered " + status);
                        }
                        PspStatusResponse snapshot = res.bodyTo(PspStatusResponse.class);
                        if (snapshot == null || !merchantOrderId.toString().equals(snapshot.merchantOrderId())
                                || snapshot.status() == null || snapshot.occurredAt() == null
                                || snapshot.pspTransactionId() == null || snapshot.pspTransactionId().isBlank()
                                || snapshot.pspTransactionId().length() > 64
                                || snapshot.amount() == null || snapshot.currency() == null) {
                            throw broken(merchantOrderId.toString(), "invalid status response");
                        }
                        return snapshot;
                    });
            return Optional.ofNullable(response);
        } catch (RestClientException e) {
            throw new ServiceUnavailableException("PSP status unavailable for order " + merchantOrderId, e);
        }
    }

    public PspRefundAcknowledgement requestRefund(UUID merchantOrderId) {
        if (apiKey.isBlank()) {
            throw new InternalServerErrorException("PSP_API_KEY is not set");
        }
        String orderId = merchantOrderId.toString();
        PspRefundAcknowledgement response;
        try {
            response = restClient.post()
                    .uri("/api/merchant/transactions/{merchantOrderId}/refund", orderId)
                    .headers(headers -> headers.setBearerAuth(apiKey))
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((req, res) -> {
                        int status = res.getStatusCode().value();
                        if (status == 200 || status == 202) {
                            return res.bodyTo(PspRefundAcknowledgement.class);
                        }
                        if (status >= 500 || status == 429 || status == 408) {
                            throw new ServiceUnavailableException("PSP answered " + status + " for refund " + orderId);
                        }
                        throw new InternalServerErrorException("PSP rejected refund request for order " + orderId);
                    });
        } catch (ResourceAccessException e) {
            throw new ServiceUnavailableException("PSP unreachable for refund order " + orderId, e);
        } catch (RestClientException e) {
            throw new InternalServerErrorException("Unreadable PSP refund response for order " + orderId, e);
        }
        if (response == null || !orderId.equals(response.merchantOrderId())
                || !"PENDING".equals(response.status()) && !"REFUNDED".equals(response.status())) {
            throw new InternalServerErrorException("PSP refund response for order " + orderId
                    + " breaks the contract");
        }
        return response;
    }

    private static PspTransaction check(PspInitResponse response, String orderId, Money amount) {
        if (response == null) {
            throw broken(orderId, "empty body");
        }
        String pspTransactionId = response.pspTransactionId();
        if (pspTransactionId == null || pspTransactionId.isBlank() || pspTransactionId.length() > 64) {
            throw broken(orderId, "invalid pspTransactionId");
        }
        if (!orderId.equals(response.merchantOrderId())) {
            throw broken(orderId, "different merchantOrderId");
        }
        if (response.amount() == null || response.amount().compareTo(amount.amount()) != 0
                || !amount.currency().equals(response.currency())) {
            throw broken(orderId, "different amount or currency");
        }
        PspTransactionStatus status = Arrays.stream(PspTransactionStatus.values())
                .filter(value -> value.name().equals(response.status()))
                .findFirst()
                .orElseThrow(() -> broken(orderId, "unknown status"));
        if (status.isFinal()) {
            return new PspTransaction(pspTransactionId, status, null);
        }
        if (!isWebUrl(response.paymentUrl())) {
            // The URL goes straight into the browser's location.
            throw broken(orderId, "invalid paymentUrl");
        }
        return new PspTransaction(pspTransactionId, status, response.paymentUrl());
    }

    private static boolean isWebUrl(String url) {
        if (url == null) {
            return false;
        }
        try {
            URI uri = new URI(url);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    private static InternalServerErrorException broken(String orderId, String problem) {
        return new InternalServerErrorException("PSP response for order " + orderId + " breaks the contract: " + problem);
    }
}
