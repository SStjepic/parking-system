package rs.ac.uns.sep.team15.bank.card.validation;

import rs.ac.uns.sep.team15.bank.card.model.CardBrand;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

public final class CardInputValidator {

    public static final int PAN_LENGTH = 16;

    private CardInputValidator() {
    }

    public static String normalizePan(String pan) {
        return pan == null ? "" : pan.replaceAll("[ -]", "");
    }

    public static Map<String, String> validate(CardInput input) {
        return validate(input, YearMonth.now(ZoneOffset.UTC));
    }

    public static Map<String, String> validate(CardInput input, YearMonth now) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (input == null) {
            errors.put("pan", "Card number is required");
            errors.put("expiry", "Expiry date is required");
            errors.put("securityCode", "Security code is required");
            errors.put("cardHolderName", "Card holder name is required");
            return errors;
        }

        String pan = normalizePan(input.pan());
        if (!isValidPan(pan)) {
            errors.put("pan", "Card number is not valid");
        }

        boolean expiryOk = CardExpiry.parse(input.expiry())
                .map(expiry -> CardExpiry.isUsable(expiry, now))
                .orElse(false);
        if (!expiryOk) {
            errors.put("expiry", "Expiry date is not valid (MM/YY)");
        }

        String code = input.securityCode();
        if (code == null || !code.matches("\\d{3}")) {
            errors.put("securityCode", "Security code must have 3 digits");
        }

        if (!CardHolderName.isValid(input.cardHolderName())) {
            errors.put("cardHolderName", "Card holder name is not valid");
        }
        return errors;
    }

    public static boolean isValidPan(String normalizedPan) {
        return normalizedPan != null
                && normalizedPan.matches("\\d{" + PAN_LENGTH + "}")
                && CardBrandDetector.detect(normalizedPan) != CardBrand.UNKNOWN
                && LuhnUtil.isValid(normalizedPan);
    }
}