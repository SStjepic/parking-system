package rs.ac.uns.sep.team15.bank.payment;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.payment.service.ReturnUrlValidator;

class ReturnUrlValidatorTest {

    @Test
    void absoluteHttpAndHttpsAddressesAreAccepted() {
        assertTrue(ReturnUrlValidator.isValid("http://localhost:5173/payments/return"));
        assertTrue(ReturnUrlValidator.isValid("https://psp.example.com/return?source=bank"));
    }

    @Test
    void otherShapesAreRejected() {
        for (String value : new String[]{null, "", "   ", "ftp://example.com/x", "javascript:alert(1)",
                "//evil.example.com/x", "/relative/path", "http://user:secret@example.com/x",
                "http://example.com/x#fragment", "not a url", " http://example.com/x", "http:///path",
                "http://example.com/" + "a".repeat(600)}) {
            assertFalse(ReturnUrlValidator.isValid(value), "should be rejected: " + value);
        }
    }
}