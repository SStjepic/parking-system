package rs.ac.uns.sep.team15.bank.issuing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.issuing.generator.AccountNumberGenerator;

class AccountNumberGeneratorTest {

    @Test
    void formatsKnownValues() {
        assertEquals("999000000000000151", AccountNumberGenerator.format("999", 1));
        assertEquals("999000000000012373", AccountNumberGenerator.format("999", 123));
        assertEquals("999999999999999912", AccountNumberGenerator.format("999", 9_999_999_999_999L));
        assertEquals("012000000000004214", AccountNumberGenerator.format("012", 42));
    }

    @Test
    void everyFormattedNumberIsValid() {
        for (long serial = 1; serial <= 2000; serial++) {
            String number = AccountNumberGenerator.format("999", serial);
            assertEquals(18, number.length());
            assertTrue(AccountNumberGenerator.isValid(number), number);
        }
    }

    @Test
    void changedDigitInvalidatesTheNumber() {
        assertFalse(AccountNumberGenerator.isValid("999000000000000152"));
        assertFalse(AccountNumberGenerator.isValid("999000000000000251"));
    }

    @Test
    void malformedNumbersAreInvalid() {
        assertFalse(AccountNumberGenerator.isValid(null));
        assertFalse(AccountNumberGenerator.isValid(""));
        assertFalse(AccountNumberGenerator.isValid("99900000000000015"));
        assertFalse(AccountNumberGenerator.isValid("99900000000000015a"));
    }

    @Test
    void serialOutOfRangeIsRejected() {
        assertThrows(IllegalStateException.class, () -> AccountNumberGenerator.format("999", 0));
        assertThrows(IllegalStateException.class,
                () -> AccountNumberGenerator.format("999", 10_000_000_000_000L));
    }

    @Test
    void invalidBankCodeFailsAtStartup() {
        assertThrows(IllegalStateException.class, () -> new AccountNumberGenerator(null, "99"));
        assertThrows(IllegalStateException.class, () -> new AccountNumberGenerator(null, "9999"));
        assertThrows(IllegalStateException.class, () -> new AccountNumberGenerator(null, "abc"));
        assertThrows(IllegalStateException.class, () -> new AccountNumberGenerator(null, null));
    }
}