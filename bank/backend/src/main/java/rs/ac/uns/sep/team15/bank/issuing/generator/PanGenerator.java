package rs.ac.uns.sep.team15.bank.issuing.generator;

import java.security.SecureRandom;
import java.util.Random;

import org.springframework.stereotype.Component;

import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.card.validation.LuhnUtil;

/** Generates 16-digit card numbers: 6-digit BIN of the brand + 9 random digits + Luhn check digit. */
@Component
public class PanGenerator {

    private static final int RANDOM_DIGITS = 9;

    private final Random random;

    public PanGenerator() {
        this(new SecureRandom());
    }

    /** For tests */
    public PanGenerator(Random random) {
        this.random = random;
    }

    public static String bin(CardBrand brand) {
        return switch (brand) {
            case VISA -> "400000";
            case MASTERCARD -> "510000";
            case DINACARD -> "989100";
            default -> throw new IllegalArgumentException("Unsupported card brand: " + brand);
        };
    }

    public String generate(CardBrand brand) {
        StringBuilder payload = new StringBuilder(bin(brand));
        for (int i = 0; i < RANDOM_DIGITS; i++) {
            payload.append(random.nextInt(10));
        }
        return payload.toString() + LuhnUtil.checkDigit(payload.toString());
    }
}