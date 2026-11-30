package rs.ac.uns.sep.team15.parkingsystem.vehicle;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Foreign, diplomatic and temporary plates must work, so only the length is checked, not a format or character set. */
public final class LicensePlates {

    public static final int MIN_LENGTH = 2;
    public static final int MAX_LENGTH = 12;

    private static final Pattern SEPARATORS = Pattern.compile("[\\s-]");

    private LicensePlates() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        // NFC so a decomposed "C" + combining caron is the same plate as "Č".
        String composed = Normalizer.normalize(raw, Normalizer.Form.NFC);
        return SEPARATORS.matcher(composed).replaceAll("").toUpperCase(Locale.ROOT);
    }
}
