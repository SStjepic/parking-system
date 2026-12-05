package rs.ac.uns.sep.team15.bank.issuing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.issuing.generator.AccountNumberGenerator;

@SpringBootTest
@ActiveProfiles("test")
class AccountNumberGeneratorIntegrationTest {

    @Autowired
    AccountNumberGenerator generator;
    @Autowired AccountRepository accounts;
    @Autowired BankCustomerRepository customers;

    private void saveAccount(String number) {
        BankCustomer customer = new BankCustomer();
        customer.setCustomerType(CustomerType.INDIVIDUAL);
        customer.setFullName("Test Customer");
        customer.setEmail(UUID.randomUUID() + "@test.local");
        customers.save(customer);

        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(number);
        account.setCurrency("RSD");
        accounts.saveAndFlush(account);
    }

    @Test
    void generatedNumbersAreValidAndUnique() {
        Set<String> numbers = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String number = generator.next();
            assertEquals(18, number.length());
            assertTrue(number.startsWith("999"));
            assertTrue(AccountNumberGenerator.isValid(number), number);
            assertTrue(numbers.add(number), "duplicate: " + number);
        }
    }

    @Test
    void numbersAreNotSequential() {
        long previous = Long.parseLong(generator.next().substring(3, 16));
        int ascendingByOne = 0;
        for (int i = 0; i < 50; i++) {
            long current = Long.parseLong(generator.next().substring(3, 16));
            if (current == previous + 1) {
                ascendingByOne++;
            }
            previous = current;
        }
        assertTrue(ascendingByOne < 3, "serials look sequential");
    }

    @Test
    void existingNumberIsSkipped() {
        String first = new AccountNumberGenerator(accounts, "999", new Random(7)).next();
        saveAccount(first);

        // Same seed: the first draw collides with the stored account, so the next draw must differ.
        String second = new AccountNumberGenerator(accounts, "999", new Random(7)).next();
        assertNotEquals(first, second);
        assertTrue(AccountNumberGenerator.isValid(second));
    }
}