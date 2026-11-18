package rs.ac.uns.sep.team15.bank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import rs.ac.uns.sep.team15.bank.account.Account;
import rs.ac.uns.sep.team15.bank.account.AccountRepository;
import rs.ac.uns.sep.team15.bank.customer.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.CustomerType;
import rs.ac.uns.sep.team15.bank.merchant.Merchant;
import rs.ac.uns.sep.team15.bank.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.bank.payment.BankPaymentMethod;
import rs.ac.uns.sep.team15.bank.payment.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.BankTransactionRepository;
import rs.ac.uns.sep.team15.bank.payment.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.FailureReason;

@SpringBootTest
@ActiveProfiles("test")
class SchemaMappingTest {

    @Autowired BankCustomerRepository customers;
    @Autowired AccountRepository accounts;
    @Autowired MerchantRepository merchants;
    @Autowired BankTransactionRepository transactions;

    private Account newAccount(String balance, String reserved) {
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(CustomerType.INDIVIDUAL);
        customer.setFullName("Test Korisnik");
        customer.setEmail(UUID.randomUUID() + "@test.local");
        customers.save(customer);

        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(UUID.randomUUID().toString().substring(0, 18));
        account.setCurrency("RSD");
        account.setBalance(new BigDecimal(balance));
        account.setReservedBalance(new BigDecimal(reserved));
        return account;
    }

    private Merchant newMerchant() {
        Account merchantAccount = accounts.saveAndFlush(newAccount("0", "0"));
        Merchant merchant = new Merchant();
        merchant.setPspMerchantId("M-" + UUID.randomUUID());
        merchant.setName("Parking");
        merchant.setAccount(merchantAccount);
        merchant.setHmacKeyCiphertext("cipher");
        merchant.setCallbackUrl("http://payment-processor-backend:8083/api/callbacks/bank");
        return merchants.saveAndFlush(merchant);
    }

    private BankTransaction newTransaction(Merchant merchant, String stan, Instant ts) {
        BankTransaction tx = new BankTransaction();
        tx.setMerchant(merchant);
        tx.setStan(stan);
        tx.setPspTimestamp(ts);
        tx.setAmount(new BigDecimal("250.00"));
        tx.setCurrency("RSD");
        tx.setMethod(BankPaymentMethod.CARD);
        tx.setPaymentId(UUID.randomUUID().toString());
        tx.setPaymentUrl("http://localhost:5171/pay/x");
        tx.setExpiresAt(ts.plusSeconds(600));
        return tx;
    }

    @Test
    void persistsAndReadsAccount() {
        Account saved = accounts.saveAndFlush(newAccount("100.00", "0"));
        Account loaded = accounts.findById(saved.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("100").compareTo(loaded.getBalance()));
    }

    @Test
    void databaseRejectsReservedGreaterThanBalance() {
        assertThrows(DataIntegrityViolationException.class,
                () -> accounts.saveAndFlush(newAccount("100.00", "150.00")));
    }

    @Test
    void persistsTransactionWithEnums() {
        Merchant merchant = newMerchant();
        BankTransaction tx = newTransaction(merchant, "000001", Instant.now());
        tx.changeStatus(BankTransactionStatus.FAILED);
        tx.setFailureReason(FailureReason.INSUFFICIENT_FUNDS);
        BankTransaction saved = transactions.saveAndFlush(tx);

        BankTransaction loaded = transactions.findByPaymentId(saved.getPaymentId()).orElseThrow();
        assertEquals(BankTransactionStatus.FAILED, loaded.getStatus());
        assertEquals(FailureReason.INSUFFICIENT_FUNDS, loaded.getFailureReason());
    }

    @Test
    void duplicateMerchantStanTimestampIsRejected() {
        Merchant merchant = newMerchant();
        Instant ts = Instant.now();
        transactions.saveAndFlush(newTransaction(merchant, "000002", ts));
        assertThrows(DataIntegrityViolationException.class,
                () -> transactions.saveAndFlush(newTransaction(merchant, "000002", ts)));
    }
}