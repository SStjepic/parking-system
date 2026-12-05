package rs.ac.uns.sep.team15.bank.payment.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures.Buyer;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PspSecurityFlowTest {

    private static final String HOLDER = "Petar Petrovic";

    @Autowired MockMvc mvc;
    @Autowired PaymentFixtures fixtures;
    @Autowired MerchantRepository merchants;
    @Autowired BankTransactionRepository transactions;

    private byte[] keyA;
    private byte[] keyB;
    private Merchant pspA;
    private PspClient clientA;
    private PspClient clientB;
    private String sellerTaxId;

    @BeforeEach
    void setUp() {
        keyA = new byte[32];
        keyB = new byte[32];
        SecureRandom random = new SecureRandom();
        random.nextBytes(keyA);
        random.nextBytes(keyB);
        pspA = fixtures.psp(keyA);
        Merchant pspB = fixtures.psp(keyB);
        clientA = new PspClient(mvc, keyA, pspA.getPspMerchantId());
        clientB = new PspClient(mvc, keyB, pspB.getPspMerchantId());
        sellerTaxId = fixtures.legalEntity();
    }

    private String body() {
        return clientA.initBody(sellerTaxId, "10.00", "RSD", PaymentFixtures.stan());
    }

    @Test
    void anUnsignedRequestIsRejected() throws Exception {
        mvc.perform(post("/api/bank/payments").contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void aTamperedBodyIsRejected() throws Exception {
        String signed = clientA.initBody(sellerTaxId, "10.00", "RSD", PaymentFixtures.stan());
        String sent = signed.replace("10.00", "99.00");
        clientA.initWithBodies(signed, sent).andExpect(status().isUnauthorized());
    }

    @Test
    void aRequestSignedWithAnotherKeyIsRejected() throws Exception {
        clientA.initSignedWith(keyB, body()).andExpect(status().isUnauthorized());
    }

    @Test
    void oldAndFutureRequestsAreRejected() throws Exception {
        long now = Instant.now().getEpochSecond();
        clientA.initAt(now - 600, body()).andExpect(status().isUnauthorized());
        clientA.initAt(now + 600, body()).andExpect(status().isUnauthorized());
        clientA.initAt(now - 60, body()).andExpect(status().isCreated());
    }

    @Test
    void anUnknownMerchantGetsTheSameAnswerAsABadSignature() throws Exception {
        PspClient nobody = new PspClient(mvc, keyA, "MRC-NOBODY");
        String unknown = nobody.init(nobody.initBody(sellerTaxId, "10.00", "RSD", PaymentFixtures.stan()))
                .andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();
        String badSignature = clientA.initSignedWith(keyB, body())
                .andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();
        assertEquals(badSignature, unknown);
    }

    @Test
    void anInactivePspIsForbiddenOnlyWithAValidSignature() throws Exception {
        pspA.setActive(false);
        merchants.saveAndFlush(pspA);

        clientA.init(body()).andExpect(status().isForbidden());
        clientA.initSignedWith(keyB, body()).andExpect(status().isUnauthorized());
    }

    @Test
    void aPspCannotSeeOrReverseAnotherPspsTransactions() throws Exception {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        String stan = PaymentFixtures.stan();
        String paymentId = PspClient.read(
                clientA.init(clientA.initBody(sellerTaxId, "100.00", "RSD", stan)), "$.paymentId");
        clientA.pay(paymentId, PspClient.cardJson(buyer.card(), buyer.card().cvv(), HOLDER));
        String globalId = PspClient.read(clientA.status(stan), "$.globalTransactionId");

        clientB.status(stan).andExpect(status().isNotFound());
        clientB.reverse(globalId).andExpect(status().isNotFound());

        assertEquals(BankTransactionStatus.RESERVED, transactions.findByPaymentId(paymentId).orElseThrow().getStatus());
        clientA.reverse(globalId).andExpect(status().isOk());
    }

    @Test
    void onlyThePaymentPageIsOpenAndEverythingElseIsClosed() throws Exception {
        mvc.perform(get("/api/bank/pay/does-not-exist")).andExpect(status().isNotFound());
        mvc.perform(get("/api/bank/admin")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/bank/payments/status?merchantId=x&stan=y&pspTimestamp=z"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/bank/payments/abc/reversal")).andExpect(status().isUnauthorized());

        int health = mvc.perform(get("/actuator/health")).andReturn().getResponse().getStatus();
        assertNotEquals(401, health);
        assertNotEquals(403, health);
    }
}