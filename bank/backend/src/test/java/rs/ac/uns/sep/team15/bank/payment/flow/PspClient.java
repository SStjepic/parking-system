package rs.ac.uns.sep.team15.bank.payment.flow;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import rs.ac.uns.sep.team15.bank.auth.signature.PspSignature;
import rs.ac.uns.sep.team15.bank.issuing.service.IssuedCard;

final class PspClient {

    static final String RETURN_URL = "http://localhost:5173/payments/return";
    static final String PSP_TIME = "2026-11-25T09:00:00Z";

    private final MockMvc mvc;
    private final byte[] key;
    private final String merchantId;

    PspClient(MockMvc mvc, byte[] key, String merchantId) {
        this.mvc = mvc;
        this.key = key;
        this.merchantId = merchantId;
    }

    String initBody(String sellerTaxId, String amount, String currency, String stan) {
        return "{\"merchantId\":\"" + merchantId + "\",\"sellerTaxId\":\"" + sellerTaxId + "\",\"amount\":\""
                + amount + "\",\"currency\":\"" + currency + "\",\"stan\":\"" + stan + "\",\"pspTimestamp\":\""
                + PSP_TIME + "\",\"method\":\"CARD\",\"returnUrl\":\"" + RETURN_URL + "\"}";
    }

    ResultActions init(String body) throws Exception {
        return request("POST", "/api/bank/payments", body, body, Instant.now().getEpochSecond(), key);
    }

    ResultActions initWithBodies(String signedBody, String sentBody) throws Exception {
        return request("POST", "/api/bank/payments", signedBody, sentBody, Instant.now().getEpochSecond(), key);
    }

    ResultActions initAt(long timestamp, String body) throws Exception {
        return request("POST", "/api/bank/payments", body, body, timestamp, key);
    }

    ResultActions initSignedWith(byte[] otherKey, String body) throws Exception {
        return request("POST", "/api/bank/payments", body, body, Instant.now().getEpochSecond(), otherKey);
    }

    ResultActions status(String stan) throws Exception {
        String target = "/api/bank/payments/status?merchantId=" + merchantId + "&stan=" + stan
                + "&pspTimestamp=" + PSP_TIME;
        return request("GET", target, "", "", Instant.now().getEpochSecond(), key);
    }

    ResultActions reverse(String globalTransactionId) throws Exception {
        String body = "{}";
        return request("POST", "/api/bank/payments/" + globalTransactionId + "/reversal", body, body,
                Instant.now().getEpochSecond(), key);
    }

    ResultActions form(String paymentId) throws Exception {
        return mvc.perform(get("/api/bank/pay/" + paymentId));
    }

    ResultActions pay(String paymentId, String cardJson) throws Exception {
        return mvc.perform(post("/api/bank/pay/" + paymentId + "/card")
                .contentType(MediaType.APPLICATION_JSON).content(cardJson));
    }

    static String cardJson(IssuedCard card, String cvv, String holder) {
        return "{\"pan\":\"" + card.pan() + "\",\"expiry\":\"" + card.expiryText() + "\",\"securityCode\":\""
                + cvv + "\",\"cardHolderName\":\"" + holder + "\"}";
    }

    static String read(ResultActions result, String jsonPath) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), jsonPath);
    }

    private ResultActions request(String method, String target, String signedBody, String sentBody,
                                  long timestamp, byte[] signingKey) throws Exception {
        String ts = String.valueOf(timestamp);
        String signature = PspSignature.sign(signingKey, ts, method, target,
                signedBody.getBytes(StandardCharsets.UTF_8));
        MockHttpServletRequestBuilder builder = "POST".equals(method) ? post(target) : get(target);
        builder.header("X-Merchant-Id", merchantId).header("X-Timestamp", ts).header("X-Signature", signature);
        if (!sentBody.isEmpty()) {
            builder.contentType(MediaType.APPLICATION_JSON).content(sentBody.getBytes(StandardCharsets.UTF_8));
        }
        return mvc.perform(builder);
    }
}