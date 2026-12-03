package rs.ac.uns.sep.team15.bank.card;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;
import java.util.Map;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.card.validation.CardInput;
import rs.ac.uns.sep.team15.bank.card.validation.CardInputValidator;

class CardInputValidatorTest {

    private static final YearMonth NOW = YearMonth.of(2026, 11);

    private CardInput valid() {
        return new CardInput("4111111111111111", "12/28", "123", "Petar Petrović");
    }

    @Test
    void validInputHasNoErrors() {
        assertTrue(CardInputValidator.validate(valid(), NOW).isEmpty());
    }

    @Test
    void spacesAndDashesInPanAreAccepted() {
        CardInput input = new CardInput("4111 1111-1111 1111", "12/28", "123", "Petar Petrovic");
        assertTrue(CardInputValidator.validate(input, NOW).isEmpty());
    }

    @Test
    void badLuhnIsReportedOnPanOnly() {
        CardInput input = new CardInput("4111111111111112", "12/28", "123", "Petar Petrovic");
        Map<String, String> errors = CardInputValidator.validate(input, NOW);
        assertEquals(1, errors.size());
        assertTrue(errors.containsKey("pan"));
    }

    @Test
    void unsupportedBrandIsRejected() {
        CardInput input = new CardInput("378282246310005", "12/28", "123", "Petar Petrovic");
        assertTrue(CardInputValidator.validate(input, NOW).containsKey("pan"));
    }

    @Test
    void wrongLengthIsRejected() {
        CardInput input = new CardInput("411111111111", "12/28", "123", "Petar Petrovic");
        assertTrue(CardInputValidator.validate(input, NOW).containsKey("pan"));
    }

    @Test
    void expiredCardIsRejected() {
        CardInput input = new CardInput("4111111111111111", "10/26", "123", "Petar Petrovic");
        assertTrue(CardInputValidator.validate(input, NOW).containsKey("expiry"));
    }

    @Test
    void currentMonthIsAccepted() {
        CardInput input = new CardInput("4111111111111111", "11/26", "123", "Petar Petrovic");
        assertFalse(CardInputValidator.validate(input, NOW).containsKey("expiry"));
    }

    @Test
    void badFormatsAreRejected() {
        assertTrue(CardInputValidator.validate(
                new CardInput("4111111111111111", "1228", "123", "Petar Petrovic"), NOW).containsKey("expiry"));
        assertTrue(CardInputValidator.validate(
                new CardInput("4111111111111111", "12/28", "12", "Petar Petrovic"), NOW).containsKey("securityCode"));
        assertTrue(CardInputValidator.validate(
                new CardInput("4111111111111111", "12/28", "abc", "Petar Petrovic"), NOW).containsKey("securityCode"));
        assertTrue(CardInputValidator.validate(
                new CardInput("4111111111111111", "12/28", "123", ""), NOW).containsKey("cardHolderName"));
    }

    @Test
    void nullInputReportsAllFields() {
        assertEquals(4, CardInputValidator.validate(null, NOW).size());
    }

    @Test
    void allFieldsAreReportedTogether() {
        CardInput input = new CardInput("1", "99/99", "x", "1");
        assertEquals(4, CardInputValidator.validate(input, NOW).size());
    }

    @Test
    void toStringDoesNotLeakCardData() {
        assertFalse(valid().toString().contains("4111"));
        assertFalse(valid().toString().contains("123"));
    }

    @Test
    void generatedDinaAndMastercardNumbersAreAccepted() {
        for (String pan : new String[]{"9891001234567890", "2221001234567896", "5555555555554444"}) {
            assertTrue(CardInputValidator.isValidPan(pan), pan);
        }
    }
}