package rs.ac.uns.sep.team15.bank.issuing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.validation.CardBrandDetector;
import rs.ac.uns.sep.team15.bank.card.validation.CardInputValidator;
import rs.ac.uns.sep.team15.bank.card.validation.LuhnUtil;
import rs.ac.uns.sep.team15.bank.issuing.generator.PanGenerator;

class PanGeneratorTest {

    private final PanGenerator generator = new PanGenerator();

    @Test
    void generatedNumbersAreValidForEveryAcceptedBrand() {
        for (CardBrand brand : new CardBrand[]{CardBrand.VISA, CardBrand.MASTERCARD, CardBrand.DINACARD}) {
            for (int i = 0; i < 200; i++) {
                String pan = generator.generate(brand);
                assertEquals(16, pan.length());
                assertTrue(pan.startsWith(PanGenerator.bin(brand)));
                assertTrue(LuhnUtil.isValid(pan), pan);
                assertEquals(brand, CardBrandDetector.detect(pan));
                assertTrue(CardInputValidator.isValidPan(pan), pan);
            }
        }
    }

    @Test
    void sameSeedGivesSameNumber() {
        String first = new PanGenerator(new Random(42)).generate(CardBrand.VISA);
        String second = new PanGenerator(new Random(42)).generate(CardBrand.VISA);
        assertEquals(first, second);
    }

    @Test
    void unknownBrandIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> generator.generate(CardBrand.UNKNOWN));
    }
}