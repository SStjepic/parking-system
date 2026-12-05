package rs.ac.uns.sep.team15.bank.card.validation;

import java.text.Normalizer;
import java.util.Locale;

public final class CardHolderName {

    public static final int MAX_LENGTH = 26;

    private CardHolderName() {
    }

    public static String normalize(String name) {
        if (name == null) {
            return "";
        }
        String text = name.replace("Đ", "DJ").replace("đ", "DJ");
        text = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return text.toUpperCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    public static boolean isValid(String name) {
        return normalize(name).matches("[A-Z][A-Z .'-]{1,25}");
    }

    public static boolean matches(String entered, String stored) {
        return normalize(entered).equals(normalize(stored));
    }

    public static String forCard(String fullName) {
        String normalized = normalize(fullName);
        return normalized.length() > MAX_LENGTH
                ? normalized.substring(0, MAX_LENGTH).trim()
                : normalized;
    }
}