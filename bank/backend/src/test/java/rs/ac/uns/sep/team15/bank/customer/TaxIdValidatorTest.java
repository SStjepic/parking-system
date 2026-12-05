package rs.ac.uns.sep.team15.bank.customer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.customer.validation.TaxIdValidator;

class TaxIdValidatorTest {

    @Test
    void publishedExamplesAreValid() {
        assertTrue(TaxIdValidator.isValid("109108438"));
        assertTrue(TaxIdValidator.isValid("123456788"));
    }

    @Test
    void seedNumbersAreValid() {
        for (String pib : new String[]{"100000016", "100000024", "100000032", "111111117", "999999995"}) {
            assertTrue(TaxIdValidator.isValid(pib), pib);
        }
    }

    @Test
    void wrongCheckDigitIsRejected() {
        assertFalse(TaxIdValidator.isValid("123456789"));
        assertFalse(TaxIdValidator.isValid("109108430"));
        assertFalse(TaxIdValidator.isValid("100000017"));
    }

    @Test
    void wrongShapeIsRejected() {
        for (String value : new String[]{null, "", "12345678", "1234567890", "12345678a", "012345678",
                "123 456 788", "RS123456788"}) {
            assertFalse(TaxIdValidator.isValid(value), "should be rejected: " + value);
        }
    }

    @Test
    void normalizeRemovesSpacesAndDashesOnly() {
        assertEquals("123456788", TaxIdValidator.normalize(" 123 456-788 "));
        assertEquals("", TaxIdValidator.normalize(null));
        assertTrue(TaxIdValidator.isValid(TaxIdValidator.normalize("123 456 788")));
    }

    @Test
    void checkDigitCompletesTheNumber() {
        assertEquals(8, TaxIdValidator.checkDigit("10910843"));
        assertEquals(8, TaxIdValidator.checkDigit("12345678"));
        assertEquals(6, TaxIdValidator.checkDigit("10000001"));
    }

    @Test
    void everyGeneratedNumberIsValid() {
        for (int registration = 10_000_001; registration < 10_002_000; registration++) {
            String first8 = String.valueOf(registration);
            assertTrue(TaxIdValidator.isValid(first8 + TaxIdValidator.checkDigit(first8)), first8);
        }
    }

    @Test
    void checkDigitRejectsMalformedInput() {
        assertThrows(IllegalArgumentException.class, () -> TaxIdValidator.checkDigit("1234567"));
        assertThrows(IllegalArgumentException.class, () -> TaxIdValidator.checkDigit(null));
        assertThrows(IllegalArgumentException.class, () -> TaxIdValidator.checkDigit("1234567a"));
    }
}