package rs.ac.uns.sep.team15.bank.payment.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;

import rs.ac.uns.sep.team15.bank.auth.signature.PspSignature;
import rs.ac.uns.sep.team15.bank.callback.model.OutboxStatus;
import rs.ac.uns.sep.team15.bank.callback.repository.CallbackOutboxRepository;
import rs.ac.uns.sep.team15.bank.callback.service.CallbackDeliveryService;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures.Buyer;


@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CallbackEndToEndTest {

    private static final String HOLDER = "Petar Petrovic";
    private static final String CALLBACK_PATH = "/api/bank/callback";

    private record Received(String path, Map<String, String> headers, String body) {
    }

    @Autowired MockMvc mvc;
    @Autowired PaymentFixtures fixtures;
    @Autowired MerchantRepository merchants;
    @Autowired CallbackOutboxRepository outbox;
    @Autowired CallbackDeliveryService delivery;

    private final List<Received> received = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private byte[] key;
    private Merchant psp;
    private PspClient client;
    private String sellerTaxId;

    @BeforeEach
    void setUp() throws IOException {
        outbox.deleteAll();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(CALLBACK_PATH, exchange -> {
            Map<String, String> headers = new LinkedHashMap<>();
            for (String name : List.of("X-Merchant-Id", "X-Timestamp", "X-Signature", "X-Event-Id", "Content-Type")) {
                headers.put(name, exchange.getRequestHeaders().getFirst(name));
            }
            received.add(new Received(exchange.getRequestURI().getRawPath(), headers,
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();

        key = new byte[32];
        new SecureRandom().nextBytes(key);
        psp = fixtures.psp(key);
        psp.setCallbackUrl("http://127.0.0.1:" + server.getAddress().getPort() + CALLBACK_PATH);
        merchants.saveAndFlush(psp);
        client = new PspClient(mvc, key, psp.getPspMerchantId());
        sellerTaxId = fixtures.legalEntity();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private void assertAuthentic(Received callback) {
        assertEquals(CALLBACK_PATH, callback.path());
        assertEquals(psp.getPspMerchantId(), callback.headers().get("X-Merchant-Id"));
        assertEquals("application/json", callback.headers().get("Content-Type"));
        assertTrue(PspSignature.verify(key, callback.headers().get("X-Timestamp"), "POST", callback.path(),
                callback.body().getBytes(StandardCharsets.UTF_8), callback.headers().get("X-Signature")));
        assertEquals(callback.headers().get("X-Event-Id"), JsonPath.read(callback.body(), "$.eventId"));
        assertEquals(psp.getPspMerchantId(), JsonPath.read(callback.body(), "$.merchantId"));
    }

    @Test
    void thePspReceivesAndVerifiesTheCallbacksOfAPaymentAndItsReversal() throws Exception {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        String stan = PaymentFixtures.stan();
        String paymentId = PspClient.read(
                client.init(client.initBody(sellerTaxId, "250.00", "RSD", stan)), "$.paymentId");
        client.pay(paymentId, PspClient.cardJson(buyer.card(), buyer.card().cvv(), HOLDER));

        delivery.deliverDue();

        assertEquals(1, received.size());
        Received reserved = received.get(0);
        assertAuthentic(reserved);
        assertEquals("RESERVED", JsonPath.read(reserved.body(), "$.status"));
        assertEquals(stan, JsonPath.read(reserved.body(), "$.stan"));
        assertEquals("250.00", JsonPath.read(reserved.body(), "$.amountRsd"));
        String globalId = JsonPath.read(reserved.body(), "$.globalTransactionId");

        client.reverse(globalId);
        delivery.deliverDue();

        assertEquals(2, received.size());
        Received reversed = received.get(1);
        assertAuthentic(reversed);
        assertEquals("REVERSED", JsonPath.read(reversed.body(), "$.status"));
        assertEquals(globalId, JsonPath.read(reversed.body(), "$.globalTransactionId"));
        assertTrue(!reserved.headers().get("X-Event-Id").equals(reversed.headers().get("X-Event-Id")));

        delivery.deliverDue();
        assertEquals(2, received.size());
        assertEquals(2, outbox.countByStatus(OutboxStatus.DELIVERED));
        assertEquals(0, outbox.countByStatus(OutboxStatus.PENDING));
    }

    @Test
    void aFailedPaymentIsReportedWithTheCoarseReasonOnly() throws Exception {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        String paymentId = PspClient.read(client.init(
                client.initBody(sellerTaxId, "250.00", "RSD", PaymentFixtures.stan())), "$.paymentId");
        String wrong = String.format("%03d", (Integer.parseInt(buyer.card().cvv()) + 1) % 1000);
        client.pay(paymentId, PspClient.cardJson(buyer.card(), wrong, HOLDER));

        delivery.deliverDue();

        assertEquals(1, received.size());
        assertAuthentic(received.get(0));
        assertEquals("FAILED", JsonPath.read(received.get(0).body(), "$.status"));
        assertEquals("INVALID_CARD_DATA", JsonPath.read(received.get(0).body(), "$.failureReason"));
    }

    @Test
    void anUnreachablePspKeepsTheEventForALaterAttempt() throws Exception {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        String paymentId = PspClient.read(client.init(
                client.initBody(sellerTaxId, "250.00", "RSD", PaymentFixtures.stan())), "$.paymentId");
        client.pay(paymentId, PspClient.cardJson(buyer.card(), buyer.card().cvv(), HOLDER));
        server.stop(0);

        delivery.deliverDue();

        assertEquals(0, received.size());
        assertEquals(1, outbox.countByStatus(OutboxStatus.PENDING));
        assertEquals(0, outbox.countByStatus(OutboxStatus.DELIVERED));
    }
}