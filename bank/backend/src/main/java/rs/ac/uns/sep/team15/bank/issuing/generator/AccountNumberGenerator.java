package rs.ac.uns.sep.team15.bank.issuing.generator;

import java.security.SecureRandom;
import java.util.Random;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;

/**
 * Generates 18-digit account numbers: 3-digit bank code + 13-digit random serial + 2 check digits
 * (ISO 7064 mod 97-10). A valid number always satisfies: number mod 97 == 1.
 * The serial is random, so numbers reveal nothing about how many accounts exist or their order.
 * Uniqueness is checked here and enforced by the UNIQUE constraint on account.account_number.
 */
@Component
public class AccountNumberGenerator {

    private static final long MAX_SERIAL = 9_999_999_999_999L;
    private static final int MAX_ATTEMPTS = 10;

    private final AccountRepository accounts;
    private final String bankCode;
    private final Random random;

    @Autowired
    public AccountNumberGenerator(AccountRepository accounts, @Value("${app.bank.code}") String bankCode) {
        this(accounts, bankCode, new SecureRandom());
    }

    /** For tests */
    public AccountNumberGenerator(AccountRepository accounts, String bankCode, Random random) {
        if (bankCode == null || !bankCode.matches("\\d{3}")) {
            throw new IllegalStateException("app.bank.code must have exactly 3 digits");
        }
        this.accounts = accounts;
        this.bankCode = bankCode;
        this.random = random;
    }

    public String next() {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String number = format(bankCode, 1 + random.nextLong(MAX_SERIAL));
            if (!accounts.existsByAccountNumber(number)) {
                return number;
            }
        }
        throw new IllegalStateException("Could not generate a unique account number");
    }

    public static String format(String bankCode, long serial) {
        if (serial < 1 || serial > MAX_SERIAL) {
            throw new IllegalStateException("Account number serial is out of range");
        }
        String body = bankCode + String.format("%013d", serial);
        long control = 98 - (Long.parseLong(body) * 100 % 97);
        return body + String.format("%02d", control);
    }

    public static boolean isValid(String number) {
        return number != null && number.matches("\\d{18}") && Long.parseLong(number) % 97 == 1;
    }
}