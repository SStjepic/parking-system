package rs.ac.uns.sep.team15.bank.payment;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.SecureRandom;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import rs.ac.uns.sep.team15.bank.auth.signature.PspSignature;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentStatusControllerTest {

    private static final String PATH = "/api/bank/payments/status";
    private static final String TIME = "2026-11-25T09:00:00Z";

    @Autowired MockMvc mvc;
    @Autowired PaymentFixtures fixtures;

    private byte[] key;
    private Merchant psp;
    private String sellerTaxId;

    @BeforeEach
    void setUp() {
        key = new byte[32];
        new SecureRandom().nextBytes(key);
        psp = fixtures.psp(key);
        sellerTaxId = fixtures.legalEntity();
    }

    private ResultActions signedGet(String merchantId, String stan, String timestamp) throws Exception {
        String query = "merchantId=" + merchantId + "&stan=" + stan + "&pspTimestamp=" + timestamp;
        String ts = String.valueOf(Instant.now().getEpochSecond());
        String signature = PspSignature.sign(key, ts, "GET", PATH + "?" + query, new byte[0]);
        return mvc.perform(get(PATH + "?" + query)
                .header("X-Merchant-Id", psp.getPspMerchantId())
                .header("X-Timestamp", ts)
                .header("X-Signature", signature));
    }

    @Test
    void signedQueryReturnsTheStatus() throws Exception {
        String stan = PaymentFixtures.stan();
        fixtures.payment(psp, sellerTaxId, stan, "100.00");

        signedGet(psp.getPspMerchantId(), stan, TIME)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.stan").value(stan))
                .andExpect(jsonPath("$.amountRsd").value("100.00"))
                .andExpect(jsonPath("$.failureReason").doesNotExist());
    }

    @Test
    void anUnsignedQueryIsRejected() throws Exception {
        mvc.perform(get(PATH + "?merchantId=x&stan=y&pspTimestamp=" + TIME)).andExpect(status().isUnauthorized());
    }

    @Test
    void anUnknownTransactionIsNotFound() throws Exception {
        signedGet(psp.getPspMerchantId(), "DOES-NOT-EXIST", TIME).andExpect(status().isNotFound());
    }

    @Test
    void anotherMerchantIdInTheQueryIsNotFound() throws Exception {
        String stan = PaymentFixtures.stan();
        fixtures.payment(psp, sellerTaxId, stan, "100.00");
        signedGet("MRC-SOMEONE-ELSE", stan, TIME).andExpect(status().isNotFound());
    }

    @Test
    void aMissingParameterIsABadRequest() throws Exception {
        String query = "merchantId=" + psp.getPspMerchantId() + "&stan=ABC";
        String ts = String.valueOf(Instant.now().getEpochSecond());
        String signature = PspSignature.sign(key, ts, "GET", PATH + "?" + query, new byte[0]);
        mvc.perform(get(PATH + "?" + query)
                        .header("X-Merchant-Id", psp.getPspMerchantId())
                        .header("X-Timestamp", ts)
                        .header("X-Signature", signature))
                .andExpect(status().isBadRequest());
    }
}