package rs.ac.uns.sep.team15.bank.issuing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.issuing.generator.TemporaryPasswordGenerator;

class TemporaryPasswordGeneratorTest {

    private final TemporaryPasswordGenerator generator = new TemporaryPasswordGenerator();

    @Test
    void passwordsHaveExpectedLengthAndCharacterClasses() {
        for (int i = 0; i < 500; i++) {
            String password = generator.generate();
            assertEquals(TemporaryPasswordGenerator.LENGTH, password.length());
            assertTrue(password.matches(".*[A-Z].*"), password);
            assertTrue(password.matches(".*[a-z].*"), password);
            assertTrue(password.matches(".*[0-9].*"), password);
        }
    }

    @Test
    void passwordsDoNotContainConfusingCharacters() {
        for (int i = 0; i < 500; i++) {
            assertTrue(generator.generate().matches("[A-HJ-NP-Za-km-z2-9]+"));
        }
    }

    @Test
    void passwordsAreUnique() {
        Set<String> passwords = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            assertTrue(passwords.add(generator.generate()));
        }
    }
}