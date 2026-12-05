package rs.ac.uns.sep.team15.bank.payment.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures;
import rs.ac.uns.sep.team15.bank.payment.PaymentFixtures.Buyer;


@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentConcurrencyFlowTest {

    private static final String HOLDER = "Petar Petrovic";

    private record Answer(int status, String body) {
    }

    @Autowired MockMvc mvc;
    @Autowired PaymentFixtures fixtures;
    @Autowired AccountRepository accounts;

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

    private <T> List<T> inParallel(List<Callable<T>> tasks) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        for (Callable<T> task : tasks) {
            futures.add(executor.submit(() -> {
                go.await();
                return task.call();
            }));
        }
        go.countDown();
        List<T> results = new ArrayList<>();
        for (Future<T> future : futures) {
            results.add(future.get());
        }
        executor.shutdown();
        return results;
    }

    private String newPayment(String amount, String stan) throws Exception {
        return PspClient.read(client.init(client.initBody(sellerTaxId, amount, "RSD", stan))
                .andExpect(status().isCreated()), "$.paymentId");
    }

    private BigDecimal reserved(Buyer buyer) {
        return accounts.findById(buyer.accountId()).orElseThrow().getReservedBalance();
    }

    private static long count(List<Answer> answers, int status) {
        return answers.stream().filter(a -> a.status() == status).count();
    }

    @Test
    void aDoubleClickOnTheSameFormPaysOnce() throws Exception {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        String paymentId = newPayment("250.00", PaymentFixtures.stan());
        String card = PspClient.cardJson(buyer.card(), buyer.card().cvv(), HOLDER);

        List<Callable<Answer>> clicks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            clicks.add(() -> {
                var response = client.pay(paymentId, card).andReturn().getResponse();
                return new Answer(response.getStatus(), response.getContentAsString());
            });
        }
        List<Answer> answers = inParallel(clicks);

        assertEquals(1, count(answers, 200), answers.toString());
        assertEquals(4, count(answers, 410), answers.toString());
        assertTrue(answers.stream().filter(a -> a.status() == 200).findFirst().orElseThrow()
                .body().contains("\"outcome\":\"SUCCESS\""));
        assertEquals(0, new BigDecimal("250.00").compareTo(reserved(buyer)));
    }

    @Test
    void identicalInitRequestsCreateOneTransaction() throws Exception {
        String body = client.initBody(sellerTaxId, "42.00", "RSD", PaymentFixtures.stan());

        List<Callable<Answer>> requests = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            requests.add(() -> {
                var response = client.init(body).andReturn().getResponse();
                return new Answer(response.getStatus(), response.getContentAsString());
            });
        }
        List<Answer> answers = inParallel(requests);

        assertEquals(1, count(answers, 201), answers.toString());
        assertEquals(3, count(answers, 200), answers.toString());
        long distinctIds = answers.stream()
                .map(a -> com.jayway.jsonpath.JsonPath.<String>read(a.body(), "$.paymentId")).distinct().count();
        assertEquals(1, distinctIds);
    }

    @Test
    void paymentsFromOneAccountNeverReserveMoreThanTheBalance() throws Exception {
        Buyer buyer = fixtures.buyer("100.00", HOLDER, CardBrand.VISA);
        String card = PspClient.cardJson(buyer.card(), buyer.card().cvv(), HOLDER);
        List<String> paymentIds = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            paymentIds.add(newPayment("30.00", PaymentFixtures.stan()));
        }

        List<Callable<Answer>> payments = new ArrayList<>();
        for (String paymentId : paymentIds) {
            payments.add(() -> {
                var response = client.pay(paymentId, card).andReturn().getResponse();
                return new Answer(response.getStatus(), response.getContentAsString());
            });
        }
        List<Answer> answers = inParallel(payments);

        long successes = answers.stream().filter(a -> a.body().contains("\"outcome\":\"SUCCESS\"")).count();
        BigDecimal reserved = reserved(buyer);
        assertEquals(0, BigDecimal.valueOf(30).multiply(BigDecimal.valueOf(successes)).compareTo(reserved),
                "successes " + successes + ", reserved " + reserved);
        assertTrue(reserved.compareTo(new BigDecimal("100.00")) <= 0);
        assertTrue(successes >= 1 && successes <= 3, "successes: " + successes);
    }

    @Test
    void parallelReversalsReleaseTheFundsOnlyOnce() throws Exception {
        Buyer buyer = fixtures.buyer("1000.00", HOLDER, CardBrand.VISA);
        String card = PspClient.cardJson(buyer.card(), buyer.card().cvv(), HOLDER);
        String firstStan = PaymentFixtures.stan();
        client.pay(newPayment("100.00", firstStan), card).andExpect(status().isOk());
        client.pay(newPayment("150.00", PaymentFixtures.stan()), card).andExpect(status().isOk());
        String globalId = PspClient.read(client.status(firstStan), "$.globalTransactionId");

        List<Callable<Answer>> reversals = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            reversals.add(() -> {
                var response = client.reverse(globalId).andReturn().getResponse();
                return new Answer(response.getStatus(), response.getContentAsString());
            });
        }
        List<Answer> answers = inParallel(reversals);

        assertEquals(4, count(answers, 200), answers.toString());
        assertTrue(answers.stream().allMatch(a -> a.body().contains("\"status\":\"REVERSED\"")));
        assertEquals(0, new BigDecimal("150.00").compareTo(reserved(buyer)));
    }
}