package rs.ac.uns.sep.team15.bank.card.validation;

import rs.ac.uns.sep.team15.bank.card.model.CardBrand;

public final class CardBrandDetector {

    private CardBrandDetector() {
    }

    public static CardBrand detect(String pan) {
        if (pan == null || !pan.matches("\\d{13,19}")) {
            return CardBrand.UNKNOWN;
        }
        if (pan.startsWith("4")) {
            return CardBrand.VISA;
        }
        int firstTwo = Integer.parseInt(pan.substring(0, 2));
        int firstFour = Integer.parseInt(pan.substring(0, 4));
        if ((firstTwo >= 51 && firstTwo <= 55) || (firstFour >= 2221 && firstFour <= 2720)) {
            return CardBrand.MASTERCARD;
        }
        if (pan.startsWith("9891")) {
            return CardBrand.DINACARD;
        }
        return CardBrand.UNKNOWN;
    }
}