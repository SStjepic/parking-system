package rs.ac.uns.sep.team15.bank.callback.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.model.FailureReason;

class CallbackPayloadFactoryTest {

    private BankTransaction transaction() {
        Merchant merchant = new Merchant();
        merchant.setPspMerchantId("MRC-DEV-PSP");
        BankTransaction transaction = new BankTransaction();
        transaction.setMerchant(merchant);
        transaction.setStan("STAN-0001");
        transaction.setPspTimestamp(Instant.parse("2026-11-25T09:00:00Z"));
        transaction.setAmount(new BigDecimal("10.00"));
        transaction.setCurrency("EUR");
        transaction.setAmountRsd(new BigDecimal("1175.00"));
        return transaction;
    }

    @Test
    void aReservedPaymentCarriesTheBankIdentifiers() {
        BankTransaction transaction = transaction();
        transaction.setGlobalTransactionId("gtx-1");
        transaction.setAcquirerTimestamp(Instant.parse("2026-11-25T09:04:12Z"));
        transaction.changeStatus(BankTransactionStatus.RESERVED);

        String json = CallbackPayloadFactory.build("evt-1", transaction);

        assertTrue(json.contains("\"eventId\":\"evt-1\""));
        assertTrue(json.contains("\"merchantId\":\"MRC-DEV-PSP\""));
        assertTrue(json.contains("\"stan\":\"STAN-0001\""));
        assertTrue(json.contains("\"pspTimestamp\":\"2026-11-25T09:00:00Z\""));
        assertTrue(json.contains("\"status\":\"RESERVED\""));
        assertTrue(json.contains("\"globalTransactionId\":\"gtx-1\""));
        assertTrue(json.contains("\"acquirerTimestamp\":\"2026-11-25T09:04:12Z\""));
        assertTrue(json.contains("\"amount\":\"10.00\""));
        assertTrue(json.contains("\"currency\":\"EUR\""));
        assertTrue(json.contains("\"amountRsd\":\"1175.00\""));
        assertTrue(json.contains("\"failureReason\":null"));
    }

    @Test
    void aFailedPaymentShowsOnlyTheCoarseReason() {
        BankTransaction transaction = transaction();
        transaction.setFailureReason(FailureReason.INVALID_CVV);
        transaction.changeStatus(BankTransactionStatus.FAILED);

        String json = CallbackPayloadFactory.build("evt-2", transaction);

        assertTrue(json.contains("\"status\":\"FAILED\""));
        assertTrue(json.contains("\"failureReason\":\"INVALID_CARD_DATA\""));
        assertFalse(json.contains("INVALID_CVV"));
        assertTrue(json.contains("\"globalTransactionId\":null"));
    }

    @Test
    void aTransactionThatIsStillOpenIsNeverReported() {
        assertThrows(IllegalArgumentException.class,
                () -> CallbackPayloadFactory.build("evt-3", transaction()));
    }

    @Test
    void textIsEscaped() {
        assertEquals("\"a\\\"b\\\\c\\n\"", CallbackPayloadFactory.quote("a\"b\\c\n"));
        assertEquals("null", CallbackPayloadFactory.quote(null));
    }
}