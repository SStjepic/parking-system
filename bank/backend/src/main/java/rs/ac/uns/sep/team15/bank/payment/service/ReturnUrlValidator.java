package rs.ac.uns.sep.team15.bank.payment.service;

import java.net.URI;
import java.net.URISyntaxException;


public final class ReturnUrlValidator {

    public static final int MAX_LENGTH = 512;

    private ReturnUrlValidator() {
    }

    public static boolean isValid(String value) {
        if (value == null || value.isBlank() || value.length() > MAX_LENGTH || !value.equals(value.trim())) {
            return false;
        }
        try {
            URI uri = new URI(value);
            String scheme = uri.getScheme();
            return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && uri.getHost() != null
                    && uri.getRawUserInfo() == null
                    && uri.getRawFragment() == null;
        } catch (URISyntaxException e) {
            return false;
        }
    }
}