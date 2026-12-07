package rs.ac.uns.sep.team15.bank.employee.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class PasswordPolicyTest {

    private final PasswordPolicy policy = new PasswordPolicy();
    private static final String EMAIL = "marko.markovic@bank.example";

    @Test
    void aLongEnoughPasswordWithLettersAndDigitsIsAccepted() {
        assertTrue(policy.isValid("Correct-Horse-9-Battery", EMAIL));
        assertTrue(policy.isValid("abcdefghij12", EMAIL));
        assertTrue(policy.isValid("DevPass-Initial-2026", "admin@dev.local"));
    }

    @Test
    void aShortPasswordIsRefused() {
        assertEquals(List.of("TOO_SHORT"), policy.check("Abc1", EMAIL));
        assertTrue(policy.check("abcdefghij1", EMAIL).contains("TOO_SHORT"));
        assertEquals(List.of("TOO_SHORT"), policy.check("", EMAIL));
        assertEquals(List.of("TOO_SHORT"), policy.check(null, EMAIL));
    }

    @Test
    void thereMustBeBothALetterAndADigit() {
        assertEquals(List.of("NO_DIGIT"), policy.check("OnlyLettersHere", EMAIL));
        assertEquals(List.of("NO_LETTER"), policy.check("123456789012", EMAIL));
    }

    @Test
    void aPasswordBeyondWhatBcryptReadsIsRefused() {
        assertTrue(policy.check("a1".repeat(36), EMAIL).isEmpty());
        assertEquals(List.of("TOO_LONG"), policy.check("a1".repeat(37), EMAIL));
    }

    @Test
    void thePasswordMustNotContainTheEmailAddressOrItsLocalPart() {
        assertEquals(List.of("CONTAINS_EMAIL"), policy.check("xx-marko.markovic-9876", EMAIL));
        assertEquals(List.of("CONTAINS_EMAIL"), policy.check("Marko.Markovic@Bank.Example1", EMAIL));
        assertFalse(policy.isValid("MARKO.MARKOVIC-2026-x", EMAIL));
    }

    @Test
    void aVeryShortLocalPartDoesNotBlockHarmlessPasswords() {
        assertTrue(policy.isValid("ab-something-else-12", "ab@bank.example"));
    }

    @Test
    void severalProblemsAreAllReported() {
        assertEquals(List.of("TOO_SHORT", "NO_DIGIT"), policy.check("abc", EMAIL));
    }
}