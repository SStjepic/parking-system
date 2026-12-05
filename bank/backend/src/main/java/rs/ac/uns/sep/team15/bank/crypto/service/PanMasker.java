package rs.ac.uns.sep.team15.bank.crypto.service;

public final class PanMasker {
    private PanMasker() {
    }

    public static String mask(String pan) {
        if (pan == null) {
            return "****";
        }
        String digits = pan.replaceAll("\\D", "");
        if (digits.length() < 8) {
            return "****";
        }
        StringBuilder masked = new StringBuilder();
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && i % 4 == 0) {
                masked.append(' ');
            }
            masked.append(i < digits.length() - 4 ? '*' : digits.charAt(i));
        }
        return masked.toString();
    }
}
