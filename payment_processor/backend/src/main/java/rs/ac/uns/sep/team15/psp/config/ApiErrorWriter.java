package rs.ac.uns.sep.team15.psp.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import jakarta.servlet.http.HttpServletResponse;

/**
 * Writes the contract's error body from inside the security filter chain,
 * where Spring MVC exception handlers are not available.
 */
final class ApiErrorWriter {

    private ApiErrorWriter() {}

    /** Messages are constants without special characters, so no JSON escaping is needed. */
    static void write(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(
                "{\"code\":" + status.value() + ",\"message\":\"" + message + "\",\"errors\":{}}");
    }
}