package rs.ac.uns.sep.team15.bank.card;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.card.validation.LuhnUtil;

class LuhnUtilTest {

    @Test
    void knownValidNumbersPass() {
        assertTrue(LuhnUtil.isValid("4111111111111111"));
        assertTrue(LuhnUtil.isValid("4012888888881881"));
        assertTrue(LuhnUtil.isValid("5555555555554444"));
        assertTrue(LuhnUtil.isValid("2223003122003222"));
    }

    @Test
    void singleChangedDigitFails() {
        assertFalse(LuhnUtil.isValid("4111111111111112"));
        assertFalse(LuhnUtil.isValid("5555555555554445"));
    }

    @Test
    void nonDigitInputFails() {
        assertFalse(LuhnUtil.isValid(null));
        assertFalse(LuhnUtil.isValid(""));
        assertFalse(LuhnUtil.isValid("4111 1111 1111 1111"));
        assertFalse(LuhnUtil.isValid("41111111111111a1"));
    }

    @Test
    void checkDigitCompletesNumber() {
        assertEquals(1, LuhnUtil.checkDigit("411111111111111"));
        assertEquals(3, LuhnUtil.checkDigit("7992739871"));
    }

    @Test
    void generatedNumberIsValidForAnyPayload() {
        for (int i = 0; i < 200; i++) {
            String payload = "989100" + String.format("%09d", i * 7919L);
            assertTrue(LuhnUtil.isValid(payload + LuhnUtil.checkDigit(payload)));
        }
    }

    @Test
    void checkDigitRejectsNonDigitPayload() {
        assertThrows(IllegalArgumentException.class, () -> LuhnUtil.checkDigit("12a4"));
        assertThrows(IllegalArgumentException.class, () -> LuhnUtil.checkDigit(null));
    }
}