package rs.ac.uns.sep.team15.bank.payment.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.callback.model.CallbackOutbox;
import rs.ac.uns.sep.team15.bank.callback.repository.CallbackOutboxRepository;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.foreign.exchange.model.ExchangeRate;
import rs.ac.uns.sep.team15.bank.foreign.exchange.repository.ExchangeRateRepository;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures.Buyer;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CardPaymentFlowTest {

    private static final String HOLDER = "Petar Petrovic";

    @Autowired
    MockMvc mvc;
    @Autowired
    PaymentFixtures fixtures;
    @Autowired
    AccountRepository accounts;
    @Autowired
    BankTransactionRepository transactions;
    @Autowired
    CallbackOutboxRepository outbox;
    @Autowired
    ExchangeRateRepository exchangeRates;

    private PspClient client;
    private String sellerTaxId;

    @BeforeEach
    void setUp() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        Merchant psp = fixtures.psp(key);
        client = new PspClient(mvc, key, psp.getPspMerchantId());
        sellerTaxId = fixtures.legalEntity();
    }

    private void assertReserved(Buyer buyer, String expected) {
        BigDecimal reserved = accounts.findById(buyer.accountId()).orElseThrow().getReservedBalance();
        assertEquals(0, new BigDecimal(expected).compareTo(reserved), "reserved was " + reserved);
    }

    private List<CallbackOutbox> events(String paymentId) {
        return outbox.findByTransactionIdOrderByCreatedAtAsc(
                transactions.findByPaymentId(paymentId).orElseThrow().getId());
    }

    private void eurRate(String sellRate, Instant fetchedAt) {
        ExchangeRate rate = new ExchangeRate();
        rate.setCurrencyCode("EUR");
        rate.setSellRate(new BigDecimal(sellRate));
        rate.setSource("test");
        rate.setValidForDate(LocalDate.now());
        rate.setFetchedAt(fetchedAt);
        exchangeRates.saveAndFlush(rate);
    }

    @Test
    void aCardPaymentFromInitiationToReversal() throws Exception {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        String stan = PaymentFixtures.stan();

        var init = client.init(client.initBody(sellerTaxId, "250.00", "RSD", stan))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CREATED"));
        String paymentId = PspClient.read(init, "$.paymentId");

        client.form(paymentId).andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value("250.00"))
                .andExpect(jsonPath("$.sellerName").value(PaymentFixtures.SELLER_NAME));
        client.status(stan).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CREATED"));

        client.pay(paymentId, PspClient.cardJson(buyer.card(), buyer.card().cvv(), HOLDER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("SUCCESS"))
                .andExpect(jsonPath("$.redirectUrl").value(PspClient.RETURN_URL + "?stan=" + stan));

        var status = client.status(stan).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"));
        String globalId = PspClient.read(status, "$.globalTransactionId");
        assertReserved(buyer, "250.00");
        assertEquals(1, events(paymentId).size());
        assertTrue(events(paymentId).get(0).getPayload().contains("\"status\":\"RESERVED\""));

        client.form(paymentId).andExpect(status().isGone());

        client.reverse(globalId).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVERSED"));
        assertReserved(buyer, "0.00");
        assertEquals(2, events(paymentId).size());
        assertTrue(events(paymentId).get(1).getPayload().contains("\"status\":\"REVERSED\""));
        client.status(stan).andExpect(jsonPath("$.status").value("REVERSED"));
    }

    @Test
    void aFailedPaymentShowsOnlyACoarseReasonEverywhere() throws Exception {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        String stan = PaymentFixtures.stan();
        String paymentId = PspClient.read(
                client.init(client.initBody(sellerTaxId, "250.00", "RSD", stan)), "$.paymentId");
        String wrong = String.format("%03d", (Integer.parseInt(buyer.card().cvv()) + 1) % 1000);

        client.pay(paymentId, PspClient.cardJson(buyer.card(), wrong, HOLDER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("FAILED"))
                .andExpect(jsonPath("$.reason").value("CARD_DATA"));

        client.status(stan).andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failureReason").value("INVALID_CARD_DATA"))
                .andExpect(jsonPath("$.globalTransactionId").doesNotExist());
        assertReserved(buyer, "0.00");
        List<CallbackOutbox> events = events(paymentId);
        assertEquals(1, events.size());
        assertTrue(events.get(0).getPayload().contains("\"failureReason\":\"INVALID_CARD_DATA\""));
        assertFalse(events.get(0).getPayload().contains("INVALID_CVV"));

        client.form(paymentId).andExpect(status().isGone());
        client.pay(paymentId, PspClient.cardJson(buyer.card(), buyer.card().cvv(), HOLDER))
                .andExpect(status().isGone());
    }

    @Test
    void theLockedRateDecidesWhatIsReservedAndReleased() throws Exception {
        exchangeRates.deleteAll();
        eurRate("117.50000000", Instant.now().minusSeconds(60));
        Buyer buyer = fixtures.buyer("5000.00", HOLDER, CardBrand.VISA);
        String stan = PaymentFixtures.stan();

        var init = client.init(client.initBody(sellerTaxId, "10.00", "EUR", stan))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amountRsd").value("1175.00"))
                .andExpect(jsonPath("$.exchangeRate").value("117.50000000"));
        String paymentId = PspClient.read(init, "$.paymentId");

        client.pay(paymentId, PspClient.cardJson(buyer.card(), buyer.card().cvv(), HOLDER))
                .andExpect(jsonPath("$.outcome").value("SUCCESS"));
        assertReserved(buyer, "1175.00");
        String globalId = PspClient.read(client.status(stan), "$.globalTransactionId");

        eurRate("130.00000000", Instant.now());
        client.reverse(globalId).andExpect(status().isOk());
        assertReserved(buyer, "0.00");

        client.init(client.initBody(sellerTaxId, "10.00", "EUR", PaymentFixtures.stan()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amountRsd").value("1300.00"));
    }

    @Test
    void insufficientFundsReservesNothingAndIsReported() throws Exception {
        Buyer buyer = fixtures.buyer("100.00", HOLDER, CardBrand.MASTERCARD);
        String stan = PaymentFixtures.stan();
        String paymentId = PspClient.read(
                client.init(client.initBody(sellerTaxId, "250.00", "RSD", stan)), "$.paymentId");

        client.pay(paymentId, PspClient.cardJson(buyer.card(), buyer.card().cvv(), HOLDER))
                .andExpect(jsonPath("$.outcome").value("FAILED"))
                .andExpect(jsonPath("$.reason").value("INSUFFICIENT_FUNDS"));

        client.status(stan).andExpect(jsonPath("$.failureReason").value("INSUFFICIENT_FUNDS"));
        assertReserved(buyer, "0.00");
    }
}