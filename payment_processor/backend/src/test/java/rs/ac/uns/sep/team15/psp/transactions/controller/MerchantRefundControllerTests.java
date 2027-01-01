package rs.ac.uns.sep.team15.psp.transactions.controller;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import rs.ac.uns.sep.team15.psp.bank.client.BankPaymentClient;
import rs.ac.uns.sep.team15.psp.bank.model.BankPayment;
import rs.ac.uns.sep.team15.psp.bank.model.BankPaymentStatus;
import rs.ac.uns.sep.team15.psp.bank.repository.BankPaymentRepository;
import rs.ac.uns.sep.team15.psp.integration.CredentialGenerator;
import rs.ac.uns.sep.team15.psp.integration.MerchantIntegration;
import rs.ac.uns.sep.team15.psp.integration.MerchantIntegrationRepository;
import rs.ac.uns.sep.team15.psp.merchant.Merchant;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.support.MutableClock;
import rs.ac.uns.sep.team15.psp.support.TestClockConfig;
import rs.ac.uns.sep.team15.psp.transactions.model.MerchantRefundRequest;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.model.RefundRequestStatus;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.repository.MerchantRefundRequestRepository;
import rs.ac.uns.sep.team15.psp.transactions.repository.PspTransactionRepository;
import rs.ac.uns.sep.team15.psp.transactions.service.MerchantRefundService;
import rs.ac.uns.sep.team15.psp.transactions.service.RefundJob;
import rs.ac.uns.sep.team15.psp.webhook.repository.MerchantWebhookEventRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
@TestPropertySource(properties = "psp.refund.poll-interval-ms=3600000")
class MerchantRefundControllerTests {

    private static final Instant NOW = Instant.parse("2027-01-18T16:30:00Z");
    private static final String API_KEY = "psp_sk_test-refund-key";
    private static final String GLOBAL_TRANSACTION_ID = "GTX-refund-test";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private MerchantRepository merchants;

    @Autowired
    private MerchantIntegrationRepository integrations;

    @Autowired
    private CredentialGenerator credentials;

    @Autowired
    private PspTransactionRepository transactions;

    @Autowired
    private BankPaymentRepository bankPayments;

    @Autowired
    private MerchantRefundRequestRepository refunds;

    @Autowired
    private MerchantWebhookEventRepository webhookEvents;

    @Autowired
    private MerchantRefundService refundService;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private BankPaymentClient bankPaymentClient;

    private UUID merchantId;
    private UUID transactionId;
    private UUID merchantOrderId;
    private final List<UUID> fixtureTransactionIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        Merchant merchant = merchants.saveAndFlush(new Merchant("Refund test", "refund-" + UUID.randomUUID()
                + "@example.com", UUID.randomUUID(), NOW, "123456789"));
        merchantId = merchant.getId();
        MerchantIntegration integration = new MerchantIntegration(merchantId, NOW);
        integration.rotateApiKey(credentials.sha256Hex(API_KEY), credentials.hint(API_KEY,
                CredentialGenerator.API_KEY_PREFIX), NOW);
        integrations.saveAndFlush(integration);
        PspTransaction transaction = createSuccessfulTransaction(PaymentMethodCode.CARD, true);
        transactionId = transaction.getId();
        merchantOrderId = UUID.fromString(transaction.getMerchantOrderId());
    }

    @AfterEach
    void tearDown() {
        for (UUID id : fixtureTransactionIds) {
            jdbc.update("delete from merchant_webhook_events where transaction_id = ?", id);
            jdbc.update("delete from merchant_refund_requests where transaction_id = ?", id);
            jdbc.update("delete from bank_payments where transaction_id = ?", id);
            jdbc.update("delete from transaction_status_history where transaction_id = ?", id);
            jdbc.update("delete from transactions where id = ?", id);
        }
        if (merchantId != null) {
            jdbc.update("delete from merchant_integrations where merchant_id = ?", merchantId);
            jdbc.update("delete from merchants where id = ?", merchantId);
        }
    }

    @Test
    void refundRequestRequiresApiKey() throws Exception {
        mvc.perform(post(refundPath()))
                .andExpect(status().isUnauthorized());

        assertThat(refunds.findByTransactionId(transactionId)).isEmpty();
    }

    @Test
    void acceptsIdempotentFullRefundRequestForOwnedSuccessfulBankPayment() throws Exception {
        refundRequest().andExpect(status().isAccepted())
                .andExpect(jsonPath("$.merchantOrderId").value(merchantOrderId.toString()))
                .andExpect(jsonPath("$.status").value("PENDING"));
        refundRequest().andExpect(status().isAccepted())
                .andExpect(jsonPath("$.merchantOrderId").value(merchantOrderId.toString()))
                .andExpect(jsonPath("$.status").value("PENDING"));

        assertThat(refunds.findByTransactionId(transactionId)).get()
                .extracting(MerchantRefundRequest::getStatus).isEqualTo(RefundRequestStatus.PENDING);
        assertThat(refunds.count()).isEqualTo(1);
    }

    @Test
    void reversalCompletionUpdatesBankRefundAndQueuesOneRefundWebhook() throws Exception {
        refundRequest().andExpect(status().isAccepted());
        RefundJob job = refundService.claimBatch().stream().findFirst().orElseThrow();
        assertThat(job.globalTransactionId()).isEqualTo(GLOBAL_TRANSACTION_ID);
        assertThat(job.amount()).isEqualByComparingTo("70.00");
        refundService.retry(job.refundRequestId(), "timeout");
        assertThat(refunds.findByTransactionId(transactionId).orElseThrow().getNextAttemptAt())
                .isEqualTo(NOW.plusSeconds(10));
        clock.set(NOW.plusSeconds(10));
        assertThat(refundService.claimBatch()).singleElement().extracting(RefundJob::refundRequestId)
                .isEqualTo(job.refundRequestId());
        refundService.confirmReversal(transactionId, GLOBAL_TRANSACTION_ID);
        refundService.confirmReversal(transactionId, GLOBAL_TRANSACTION_ID);

        assertThat(refunds.findByTransactionId(transactionId).orElseThrow().getStatus())
                .isEqualTo(RefundRequestStatus.REVERSED);
        assertThat(bankPayments.findByTransactionId(transactionId).orElseThrow().getBankStatus())
                .isEqualTo(BankPaymentStatus.REVERSED);
        assertThat(webhookEvents.findAll()).filteredOn(event -> event.getEventType().equals("REFUND"))
                .singleElement().satisfies(event -> {
                    assertThat(event.getReportedStatus()).isEqualTo("REFUNDED");
                    assertThat(event.getPayload()).contains("\"type\":\"REFUND\"", "\"status\":\"REFUNDED\"");
                });
    }

    @Test
    void rejectsTransactionsThatDidNotSucceedOrHaveBankSettlement() throws Exception {
        PspTransaction noBankPayment = createSuccessfulTransaction(PaymentMethodCode.CARD, false);
        UUID noBankOrder = UUID.fromString(noBankPayment.getMerchantOrderId());
        mvc.perform(post("/api/merchant/transactions/{merchantOrderId}/refund", noBankOrder)
                        .header("Authorization", "Bearer " + API_KEY))
                .andExpect(status().isConflict());

        PspTransaction pending = PspTransaction.create(merchantId, UUID.randomUUID().toString(),
                new BigDecimal("70.00"), "RSD", NOW, UUID.randomUUID().toString(), NOW.plusSeconds(900), NOW);
        pending.selectMethod(PaymentMethodCode.CARD, NOW);
        transactions.saveAndFlush(pending);
        fixtureTransactionIds.add(pending.getId());
        mvc.perform(post("/api/merchant/transactions/{merchantOrderId}/refund", pending.getMerchantOrderId())
                        .header("Authorization", "Bearer " + API_KEY))
                .andExpect(status().isConflict());
    }

    private PspTransaction createSuccessfulTransaction(PaymentMethodCode method, boolean withBankPayment) {
        UUID orderId = UUID.randomUUID();
        PspTransaction transaction = PspTransaction.create(merchantId, orderId.toString(),
                new BigDecimal("70.00"), "RSD", NOW, UUID.randomUUID().toString(), NOW.plusSeconds(900), NOW);
        transaction.selectMethod(method, NOW);
        transaction.changeStatus(TransactionStatus.SUCCESS, NOW.plusSeconds(1));
        transactions.saveAndFlush(transaction);
        fixtureTransactionIds.add(transaction.getId());
        if (withBankPayment) {
            BankPayment payment = BankPayment.create(transaction.getId(), UUID.randomUUID().toString().replace("-", ""),
                    NOW, NOW);
            payment.attachForm("bank-payment", "http://bank.example/pay/1", NOW.plusSeconds(600),
                    new BigDecimal("70.00"), BigDecimal.ONE, NOW);
            payment.applyCallback(BankPaymentStatus.RESERVED, GLOBAL_TRANSACTION_ID, NOW, null, NOW);
            bankPayments.saveAndFlush(payment);
        }
        return transaction;
    }

    private org.springframework.test.web.servlet.ResultActions refundRequest() throws Exception {
        return mvc.perform(post(refundPath()).header("Authorization", "Bearer " + API_KEY)
                .contentType(MediaType.APPLICATION_JSON));
    }

    private String refundPath() {
        return "/api/merchant/transactions/" + merchantOrderId + "/refund";
    }
}