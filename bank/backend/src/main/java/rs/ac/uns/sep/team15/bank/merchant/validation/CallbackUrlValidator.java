package rs.ac.uns.sep.team15.bank.merchant.validation;

import java.net.URI;
import java.net.URISyntaxException;

public final class CallbackUrlValidator {

    private static final int MAX_LENGTH = 512;

    private CallbackUrlValidator() {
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
        } catch (URISyntaxException exception) {
            return false;
        }
    }
}