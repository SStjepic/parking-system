package rs.ac.uns.sep.team15.psp.integration;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import rs.ac.uns.sep.team15.psp.integration.dto.UpdateUrlsRequest;
import rs.ac.uns.sep.team15.psp.integration.dto.UrlsResponse;
import rs.ac.uns.sep.team15.psp.integration.exception.InvalidIntegrationUrlException;

@Component
public class IntegrationUrlValidator {

    private static final int MAX_LENGTH = 2048;

    // true only in dev profile (docker addresses are http://)
    @Value("${psp.integration.allow-insecure-urls:false}")
    private boolean allowInsecureUrls;

    public UrlsResponse validate(UpdateUrlsRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();

        String success = check("successUrl", request.successUrl(), errors);
        String failed = check("failedUrl", request.failedUrl(), errors);
        String error = check("errorUrl", request.errorUrl(), errors);
        String webhook = check("webhookUrl", request.webhookUrl(), errors);

        if (!errors.isEmpty()) {
            throw new InvalidIntegrationUrlException(errors);
        }
        return new UrlsResponse(success, failed, error, webhook);
    }

    private String check(String field, String raw, Map<String, String> errors) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            errors.put(field, "Field is required!");
            return null;
        }
        if (value.length() > MAX_LENGTH) {
            errors.put(field, "Maximum " + MAX_LENGTH + " characters");
            return null;
        }

        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException e) {
            errors.put(field, "Incorrect URL");
            return null;
        }

        String scheme = uri.getScheme();
        boolean schemeOk = "https".equalsIgnoreCase(scheme)
                || (allowInsecureUrls && "http".equalsIgnoreCase(scheme));
        if (!schemeOk) {
            errors.put(field, allowInsecureUrls
                    ? "URL must start with http:// or https://"
                    : "URL must start with https://");
            return null;
        }
        if (uri.getHost() == null) {
            errors.put(field, "URL must contain host");
            return null;
        }
        if (uri.getUserInfo() != null) {
            errors.put(field, "URL must not contain username and password");
            return null;
        }
        if (uri.getRawFragment() != null) {
            errors.put(field, "URL must not contain fragment (#)");
            return null;
        }
        return value;
    }
}