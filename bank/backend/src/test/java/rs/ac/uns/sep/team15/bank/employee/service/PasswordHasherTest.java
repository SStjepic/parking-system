package rs.ac.uns.sep.team15.bank.employee.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PasswordHasherTest {

    private final PasswordHasher hasher = new PasswordHasher(4);

    @Test
    void theHashIsNotThePasswordAndVerifiesIt() {
        String hash = hasher.hash("Correct-Horse-9-Battery");
        assertFalse(hash.contains("Correct-Horse"));
        assertTrue(hash.startsWith("$2"));
        assertTrue(hasher.matches("Correct-Horse-9-Battery", hash));
    }

    @Test
    void aWrongPasswordDoesNotMatch() {
        String hash = hasher.hash("Correct-Horse-9-Battery");
        assertFalse(hasher.matches("correct-horse-9-battery", hash));
        assertFalse(hasher.matches("", hash));
    }

    @Test
    void everyHashUsesItsOwnSalt() {
        assertNotEquals(hasher.hash("Correct-Horse-9-Battery"), hasher.hash("Correct-Horse-9-Battery"));
    }

    @Test
    void missingValuesNeverMatch() {
        String hash = hasher.hash("Correct-Horse-9-Battery");
        assertFalse(hasher.matches(null, hash));
        assertFalse(hasher.matches("Correct-Horse-9-Battery", null));
        assertFalse(hasher.matches("Correct-Horse-9-Battery", ""));
        assertFalse(hasher.matches("Correct-Horse-9-Battery", "not a hash"));
    }

    @Test
    void emptyPasswordsAreNotHashed() {
        assertThrows(IllegalArgumentException.class, () -> hasher.hash(""));
        assertThrows(IllegalArgumentException.class, () -> hasher.hash(null));
    }

    @Test
    void theStrengthIsChecked() {
        assertThrows(IllegalStateException.class, () -> new PasswordHasher(3));
        assertThrows(IllegalStateException.class, () -> new PasswordHasher(16));
        assertEquals(true, new PasswordHasher(12).matches("x1", new PasswordHasher(12).hash("x1")));
    }
}