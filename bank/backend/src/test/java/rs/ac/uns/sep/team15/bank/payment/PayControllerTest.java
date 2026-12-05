package rs.ac.uns.sep.team15.bank.payment;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.issuing.service.IssuedCard;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures.Buyer;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentResponse;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PayControllerTest {

    private static final String HOLDER = "Petar Petrovic";

    @Autowired MockMvc mvc;
    @Autowired PaymentFixtures fixtures;

    private Merchant psp;
    private String sellerTaxId;

    @BeforeEach
    void setUp() {
        psp = fixtures.psp();
        sellerTaxId = fixtures.legalEntity();
    }

    private InitPaymentResponse payment(String stan, String amount) {
        return fixtures.payment(psp, sellerTaxId, stan, amount);
    }

    private static String cardJson(IssuedCard card, String cvv) {
        return "{\"pan\":\"" + card.pan() + "\",\"expiry\":\"" + card.expiryText() + "\",\"securityCode\":\""
                + cvv + "\",\"cardHolderName\":\"" + HOLDER + "\"}";
    }

    private ResultActions submit(String paymentId, String json) throws Exception {
        return mvc.perform(post("/api/bank/pay/" + paymentId + "/card")
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void formDetailsAreShownForAnOpenPayment() throws Exception {
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "10.00");
        mvc.perform(get("/api/bank/pay/" + payment.paymentId()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.sellerName").value(PaymentFixtures.SELLER_NAME))
                .andExpect(jsonPath("$.amount").value("10.00"))
                .andExpect(jsonPath("$.currency").value("RSD"))
                .andExpect(jsonPath("$.acceptedBrands[0]").value("VISA"));
    }

    @Test
    void unknownPaymentIsNotFound() throws Exception {
        mvc.perform(get("/api/bank/pay/does-not-exist")).andExpect(status().isNotFound());
    }

    @Test
    void successfulPaymentRedirectsAndTheFormIsThenGone() throws Exception {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        String stan = PaymentFixtures.stan();
        InitPaymentResponse payment = payment(stan, "10.00");

        submit(payment.paymentId(), cardJson(buyer.card(), buyer.card().cvv()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.outcome").value("SUCCESS"))
                .andExpect(jsonPath("$.redirectUrl").value(PaymentFixtures.RETURN_URL + "?stan=" + stan));

        mvc.perform(get("/api/bank/pay/" + payment.paymentId())).andExpect(status().isGone());
        submit(payment.paymentId(), cardJson(buyer.card(), buyer.card().cvv())).andExpect(status().isGone());
    }

    @Test
    void wrongSecurityCodeIsReportedAsCardData() throws Exception {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "10.00");
        String wrong = String.format("%03d", (Integer.parseInt(buyer.card().cvv()) + 1) % 1000);

        submit(payment.paymentId(), cardJson(buyer.card(), wrong))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("FAILED"))
                .andExpect(jsonPath("$.reason").value("CARD_DATA"))
                .andExpect(jsonPath("$.redirectUrl").exists());
    }

    @Test
    void insufficientFundsIsReportedAsSuch() throws Exception {
        Buyer buyer = fixtures.buyer("5.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "10.00");

        submit(payment.paymentId(), cardJson(buyer.card(), buyer.card().cvv()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("FAILED"))
                .andExpect(jsonPath("$.reason").value("INSUFFICIENT_FUNDS"));
    }

    @Test
    void shapeErrorsAreReportedPerFieldAndTheFormStaysUsable() throws Exception {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "10.00");

        submit(payment.paymentId(), "{\"pan\":\"4111111111111112\",\"expiry\":\"12/30\","
                + "\"securityCode\":\"12\",\"cardHolderName\":\"\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.pan").exists())
                .andExpect(jsonPath("$.errors.securityCode").exists())
                .andExpect(jsonPath("$.errors.cardHolderName").exists());

        submit(payment.paymentId(), cardJson(buyer.card(), buyer.card().cvv()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("SUCCESS"));
    }

    @Test
    void missingBodyIsABadRequest() throws Exception {
        InitPaymentResponse payment = payment(PaymentFixtures.stan(), "10.00");
        mvc.perform(post("/api/bank/pay/" + payment.paymentId() + "/card")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }
}