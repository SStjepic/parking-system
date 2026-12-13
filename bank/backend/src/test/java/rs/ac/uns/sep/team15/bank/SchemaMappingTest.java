package rs.ac.uns.sep.team15.bank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.validation.TaxIdValidator;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;
import rs.ac.uns.sep.team15.bank.payment.model.BankPaymentMethod;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.model.FailureReason;

@SpringBootTest
@ActiveProfiles("test")
class SchemaMappingTest {

    @Autowired BankCustomerRepository customers;
    @Autowired AccountRepository accounts;
    @Autowired MerchantRepository merchants;
    @Autowired BankTransactionRepository transactions;

    private BankCustomer newCustomer(CustomerType type, String taxId) {
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(type);
        customer.setFullName("Test Customer");
        customer.setEmail(UUID.randomUUID() + "@test.local");
        customer.setTaxId(taxId);
        return customer;
    }

    private Account newAccount(String balance, String reserved, String currency) {
        return newAccount(customers.saveAndFlush(newCustomer(CustomerType.INDIVIDUAL, null)), balance, reserved, currency);
    }

    private Account newAccount(BankCustomer customer, String balance, String reserved, String currency) {
        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(UUID.randomUUID().toString().substring(0, 18));
        account.setCurrency(currency);
        account.setBalance(new BigDecimal(balance));
        account.setReservedBalance(new BigDecimal(reserved));
        return account;
    }

    private Merchant newMerchant() {
        String registration = String.format("%08d", ThreadLocalRandom.current().nextInt(10_000_001, 99_999_999));
        BankCustomer psp = customers.saveAndFlush(newCustomer(CustomerType.BUSINESS,
                registration + TaxIdValidator.checkDigit(registration)));
        accounts.saveAndFlush(newAccount(psp, "0", "0", "RSD"));
        Merchant merchant = new Merchant();
        merchant.setPspMerchantId("MRC-" + UUID.randomUUID().toString().substring(0, 12));
        merchant.setName("Test PSP");
        merchant.setPspCustomer(psp);
        merchant.setHmacKeyCiphertext("cipher");
        merchant.setCallbackUrl("http://payment-processor-backend:8083/api/bank/callback");
        return merchants.saveAndFlush(merchant);
    }

    private BankTransaction newTx(Merchant merchant, String stan, Instant ts) {
        String registration = String.format("%08d", ThreadLocalRandom.current().nextInt(10_000_001, 99_999_999));
        BankCustomer seller = customers.saveAndFlush(newCustomer(CustomerType.BUSINESS,
                registration + TaxIdValidator.checkDigit(registration)));
        BankTransaction tx = new BankTransaction();
        tx.setMerchant(merchant);
        tx.setPayeeAccount(accounts.saveAndFlush(newAccount(seller, "0", "0", "RSD")));
        tx.setPayeeTaxId(seller.getTaxId());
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
        Account saved = accounts.saveAndFlush(newAccount("100.00", "0", "RSD"));
        Account loaded = accounts.findById(saved.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("100").compareTo(loaded.getBalance()));
    }

    @Test
    void databaseRejectsReservedGreaterThanBalance() {
        assertThrows(DataIntegrityViolationException.class,
                () -> accounts.saveAndFlush(newAccount("100.00", "150.00", "RSD")));
    }

    @Test
    void databaseRejectsAccountsThatAreNotInDinars() {
        assertThrows(DataIntegrityViolationException.class,
                () -> accounts.saveAndFlush(newAccount("100.00", "0", "EUR")));
    }

    @Test
    void businessCustomerRequiresTaxId() {
        assertThrows(DataIntegrityViolationException.class,
                () -> customers.saveAndFlush(newCustomer(CustomerType.BUSINESS, null)));
    }

    @Test
    void individualCustomerMustNotHaveTaxId() {
        assertThrows(DataIntegrityViolationException.class,
                () -> customers.saveAndFlush(newCustomer(CustomerType.INDIVIDUAL, "100000016")));
    }

    @Test
    void taxIdIsUnique() {
        String taxId = "200000013";
        customers.saveAndFlush(newCustomer(CustomerType.BUSINESS, taxId));
        assertThrows(DataIntegrityViolationException.class,
                () -> customers.saveAndFlush(newCustomer(CustomerType.BUSINESS, taxId)));
        assertEquals(taxId, customers.findByTaxId(taxId).orElseThrow().getTaxId());
    }

    @Test
    void persistsTransactionWithEnumsAndPayeeAccount() {
        Merchant merchant = newMerchant();
        BankTransaction tx = newTx(merchant, "000001", Instant.now());
        tx.changeStatus(BankTransactionStatus.FAILED);
        tx.setFailureReason(FailureReason.INSUFFICIENT_FUNDS);
        BankTransaction saved = transactions.saveAndFlush(tx);

        BankTransaction loaded = transactions.findByPaymentId(saved.getPaymentId()).orElseThrow();
        assertEquals(BankTransactionStatus.FAILED, loaded.getStatus());
        assertEquals(FailureReason.INSUFFICIENT_FUNDS, loaded.getFailureReason());
        assertTrue(TaxIdValidator.isValid(loaded.getPayeeTaxId()));
    }

    @Test
    void duplicateMerchantStanTimestampIsRejected() {
        Merchant merchant = newMerchant();
        Instant ts = Instant.now();
        transactions.saveAndFlush(newTx(merchant, "000002", ts));
        assertThrows(DataIntegrityViolationException.class,
                () -> transactions.saveAndFlush(newTx(merchant, "000002", ts)));
    }
}