package rs.ac.uns.sep.team15.bank.card;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.validation.CardBrandDetector;

class CardBrandDetectorTest {

    @Test
    void visaStartsWithFour() {
        assertEquals(CardBrand.VISA, CardBrandDetector.detect("4111111111111111"));
    }

    @Test
    void mastercardFiftyOneToFiftyFive() {
        assertEquals(CardBrand.MASTERCARD, CardBrandDetector.detect("5105105105105100"));
        assertEquals(CardBrand.MASTERCARD, CardBrandDetector.detect("5555555555554444"));
    }

    @Test
    void mastercardTwoSeriesBoundaries() {
        assertEquals(CardBrand.MASTERCARD, CardBrandDetector.detect("2221001234567896"));
        assertEquals(CardBrand.MASTERCARD, CardBrandDetector.detect("2720999999999996"));
        assertEquals(CardBrand.UNKNOWN, CardBrandDetector.detect("2721999999999995"));
    }

    @Test
    void dinaCardStartsWith9891() {
        assertEquals(CardBrand.DINACARD, CardBrandDetector.detect("9891001234567890"));
    }

    @Test
    void unknownForOtherOrMalformedInput() {
        assertEquals(CardBrand.UNKNOWN, CardBrandDetector.detect("3782822463100005"));
        assertEquals(CardBrand.UNKNOWN, CardBrandDetector.detect("411111"));
        assertEquals(CardBrand.UNKNOWN, CardBrandDetector.detect("4111 1111 1111 1111"));
        assertEquals(CardBrand.UNKNOWN, CardBrandDetector.detect(null));
    }
}