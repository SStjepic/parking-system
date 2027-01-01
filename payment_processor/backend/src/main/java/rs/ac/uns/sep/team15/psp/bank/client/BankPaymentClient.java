package rs.ac.uns.sep.team15.psp.bank.client;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import rs.ac.uns.sep.team15.psp.bank.dto.BankStatusSnapshot;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;


import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.bank.config.BankProperties;
import rs.ac.uns.sep.team15.psp.bank.dto.BankInitRequest;
import rs.ac.uns.sep.team15.psp.bank.dto.BankInitResponse;
import rs.ac.uns.sep.team15.psp.bank.dto.BankReversalRequest;
import rs.ac.uns.sep.team15.psp.bank.dto.BankReversalResponse;
import rs.ac.uns.sep.team15.psp.common.security.HmacSigner;
import rs.ac.uns.sep.team15.psp.bank.exception.BankRejectedException;
import rs.ac.uns.sep.team15.psp.bank.exception.BankUnavailableException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** PSP -> Bank: creates a bank payment form (PSP -> Bank contract, POST /api/bank/payments). */
@Component
@Slf4j
public class BankPaymentClient {

    private static final String PAYMENTS_PATH = "/api/bank/payments";

    private final RestClient restClient;
    private final BankProperties properties;
    private final HmacSigner signer;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public BankPaymentClient(@Qualifier("bankRestClient") RestClient restClient, BankProperties properties,
                             HmacSigner signer, ObjectMapper objectMapper, Clock clock) {
        this.restClient = restClient;
        this.properties = properties;
        this.signer = signer;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * Safe to repeat with the same request: the bank is idempotent on (merchant, stan, pspTimestamp).
     *
     * @throws BankRejectedException    definitive failure; the PSP transaction must become ERROR
     * @throws BankUnavailableException unknown outcome; the buyer may simply try again
     */
    public BankInitResponse createPayment(BankInitRequest request) {
        // The exact bytes that are signed are the exact bytes that are sent.
        byte[] body = serialize(request);
        URI uri = UriComponentsBuilder.fromUriString(properties.baseUrl()).path(PAYMENTS_PATH).build().toUri();
        String timestamp = String.valueOf(clock.instant().getEpochSecond());
        String signature = signer.sign(properties.hmacKeyBytes(), timestamp, "POST", uri.getRawPath(), body);

        BankInitResponse response;
        try {
            response = restClient.post()
                    .uri(uri)
                    .headers(h -> {
                        h.set("X-Merchant-Id", properties.merchantId());
                        h.set("X-Timestamp", timestamp);
                        h.set("X-Signature", signature);
                    })
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .exchange((req, res) -> {
                        int status = res.getStatusCode().value();
                        if (status == 200 || status == 201) {
                            return res.bodyTo(BankInitResponse.class);
                        }
                        log.warn("Bank answered HTTP {} to payment init for stan {}", status, request.stan());
                        if (status >= 500 || status == 408 || status == 429) {
                            throw new BankUnavailableException("Bank answered " + status);
                        }
                        throw new BankRejectedException("Bank answered " + status);
                    });
        } catch (ResourceAccessException e) {
            throw new BankUnavailableException("Bank unreachable", e);
        } catch (RestClientException e) {
            throw new BankUnavailableException("Unreadable bank response", e);
        }

        validate(request, response);
        return response;
    }

    public Optional<BankStatusSnapshot> getStatus(String stan, Instant pspTimestamp) {
        URI uri = UriComponentsBuilder.fromUriString(properties.baseUrl()).path(PAYMENTS_PATH + "/status")
                .queryParam("merchantId", "{merchant}").queryParam("stan", "{stan}")
                .queryParam("pspTimestamp", "{timestamp}").encode()
                .buildAndExpand(properties.merchantId(), stan, pspTimestamp.toString()).toUri();
        String timestamp = String.valueOf(clock.instant().getEpochSecond());
        String signature = signer.sign(properties.hmacKeyBytes(), timestamp, "GET",
                uri.getRawPath() + "?" + uri.getRawQuery(), new byte[0]);

        try {
            BankStatusSnapshot result = restClient.get().uri(uri)
                    .headers(h -> {
                        h.set("X-Merchant-Id", properties.merchantId());
                        h.set("X-Timestamp", timestamp);
                        h.set("X-Signature", signature);
                    })
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 404) return null;
                        if (status != 200) throw new BankUnavailableException("Bank status answered " + status);
                        BankStatusSnapshot snapshot = response.bodyTo(BankStatusSnapshot.class);
                        if (snapshot == null || !properties.merchantId().equals(snapshot.merchantId())
                                || !stan.equals(snapshot.stan()) || !pspTimestamp.equals(snapshot.pspTimestamp())
                                || snapshot.amount() == null || snapshot.currency() == null) {
                            throw new BankUnavailableException("Invalid bank status response");
                        }
                        return snapshot;
                    });
            return Optional.ofNullable(result);
        } catch (RestClientException e) {
            throw new BankUnavailableException("Bank status unavailable", e);
        }
    }

    public void reversePayment(String globalTransactionId, BigDecimal amount, String currency) {
        if (globalTransactionId == null || !globalTransactionId.matches("[A-Za-z0-9._-]{1,64}")) {
            throw new BankRejectedException("Invalid bank transaction reference");
        }
        String path = PAYMENTS_PATH + "/" + globalTransactionId + "/reversal";
        URI uri = UriComponentsBuilder.fromUriString(properties.baseUrl()).path(path).build().toUri();
        byte[] body = serialize(new BankReversalRequest("PARKING_REFUND"));
        String timestamp = String.valueOf(clock.instant().getEpochSecond());
        String signature = signer.sign(properties.hmacKeyBytes(), timestamp, "POST", uri.getRawPath(), body);

        BankReversalResponse response;
        try {
            response = restClient.post()
                    .uri(uri)
                    .headers(h -> {
                        h.set("X-Merchant-Id", properties.merchantId());
                        h.set("X-Timestamp", timestamp);
                        h.set("X-Signature", signature);
                    })
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .exchange((req, res) -> {
                        int status = res.getStatusCode().value();
                        if (status == 200) {
                            return res.bodyTo(BankReversalResponse.class);
                        }
                        if (status >= 500 || status == 408 || status == 429) {
                            throw new BankUnavailableException("Bank answered " + status + " to reversal");
                        }
                        throw new BankRejectedException("Bank rejected reversal with HTTP " + status);
                    });
        } catch (ResourceAccessException e) {
            throw new BankUnavailableException("Bank reversal outcome is unknown", e);
        } catch (RestClientException e) {
            throw new BankUnavailableException("Unreadable bank reversal response", e);
        }
        if (response == null || !properties.merchantId().equals(response.merchantId())
                || !"REVERSED".equals(response.status())
                || !globalTransactionId.equals(response.globalTransactionId())
                || !currency.equals(response.currency()) || !matchesAmount(amount, response.amount())) {
            throw new BankRejectedException("Bank reversal response does not match the stored payment");
        }
    }

    private byte[] serialize(BankInitRequest request) {
        try {
            return objectMapper.writeValueAsBytes(request);
        } catch (JacksonException e) {
            throw new IllegalStateException("Cannot serialize bank request", e);
        }
    }

    private byte[] serialize(BankReversalRequest request) {
        try {
            return objectMapper.writeValueAsBytes(request);
        } catch (JacksonException e) {
            throw new IllegalStateException("Cannot serialize bank reversal request", e);
        }
    }

    private boolean matchesAmount(BigDecimal expected, String actual) {
        if (actual == null) {
            return false;
        }
        try {
            return expected.compareTo(new BigDecimal(actual)) == 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Never trust the answer blindly: it must echo our amount and point to the bank's own page. */
    private void validate(BankInitRequest request, BankInitResponse response) {
        boolean valid = response != null
                && hasText(response.paymentId())
                && hasText(response.paymentUrl())
                && response.expiresAt() != null
                && response.amount() != null
                && new BigDecimal(request.amount()).compareTo(response.amount()) == 0
                && request.currency().equals(response.currency())
                && isAllowedRedirect(response.paymentUrl());
        if (!valid) {
            throw new BankRejectedException("Invalid bank response for stan " + request.stan());
        }
    }

    /** The buyer's browser is sent to this URL, so it must stay on the bank's origin (no open redirect). */
    private boolean isAllowedRedirect(String paymentUrl) {
        String origin = properties.allowedRedirectOrigin().replaceAll("/+$", "");
        return paymentUrl.startsWith(origin + "/");
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}