package rs.ac.uns.sep.team15.bank.payment;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import rs.ac.uns.sep.team15.bank.auth.signature.PspSignature;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.validation.CardInput;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures.Buyer;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentResponse;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;
import rs.ac.uns.sep.team15.bank.payment.service.CardPaymentService;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentReversalControllerTest {

    private static final String HOLDER = "Petar Petrovic";

    @Autowired MockMvc mvc;
    @Autowired PaymentFixtures fixtures;
    @Autowired CardPaymentService cardPayments;
    @Autowired BankTransactionRepository transactions;

    private byte[] key;
    private Merchant psp;
    private String gid;

    @BeforeEach
    void setUp() {
        key = new byte[32];
        new SecureRandom().nextBytes(key);
        psp = fixtures.psp(key);
        String sellerTaxId = fixtures.legalEntity();
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = fixtures.payment(psp, sellerTaxId, PaymentFixtures.stan(), "100.00");
        cardPayments.pay(payment.paymentId(), new CardInput(buyer.card().pan(), buyer.card().expiryText(),
                buyer.card().cvv(), HOLDER));
        gid = transactions.findByPaymentId(payment.paymentId()).orElseThrow().getGlobalTransactionId();
    }

    private ResultActions signedPost(String globalId, String body) throws Exception {
        String path = "/api/bank/payments/" + globalId + "/reversal";
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String signature = PspSignature.sign(key, timestamp, "POST", path, bytes);
        var request = post(path)
                .header("X-Merchant-Id", psp.getPspMerchantId())
                .header("X-Timestamp", timestamp)
                .header("X-Signature", signature);
        if (!body.isEmpty()) {
            request.contentType(MediaType.APPLICATION_JSON).content(bytes);
        }
        return mvc.perform(request);
    }

    @Test
    void aSignedReversalReturnsTheReversedStatusAndARepeatIsAccepted() throws Exception {
        signedPost(gid, "{\"reason\":\"SESSION_NOT_ACTIVATED\"}")
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.status").value("REVERSED"))
                .andExpect(jsonPath("$.globalTransactionId").value(gid))
                .andExpect(jsonPath("$.amountRsd").value("100.00"));

        signedPost(gid, "{}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVERSED"));
    }

    @Test
    void theBodyIsOptional() throws Exception {
        signedPost(gid, "").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVERSED"));
    }

    @Test
    void anUnsignedReversalIsRejected() throws Exception {
        mvc.perform(post("/api/bank/payments/" + gid + "/reversal")).andExpect(status().isUnauthorized());
    }

    @Test
    void anUnknownTransactionIsNotFound() throws Exception {
        signedPost("does-not-exist", "{}").andExpect(status().isNotFound());
    }

    @Test
    void anInvalidReasonIsABadRequest() throws Exception {
        signedPost(gid, "{\"reason\":\"<script>\"}").andExpect(status().isBadRequest());
    }
}