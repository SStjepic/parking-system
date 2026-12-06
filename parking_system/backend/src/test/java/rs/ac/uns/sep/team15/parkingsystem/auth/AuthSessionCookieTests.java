package rs.ac.uns.sep.team15.parkingsystem.auth;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import rs.ac.uns.sep.team15.parkingsystem.payment.controller.WebhookController;
import rs.ac.uns.sep.team15.parkingsystem.support.TestWebhooks;

import static org.assertj.core.api.Assertions.assertThat;

/** Cookie attributes and session timeout come from the embedded Tomcat, which MockMvc doesn't run. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AuthSessionCookieTests.SessionProbeController.class)
class AuthSessionCookieTests {

    private final HttpClient http = HttpClient.newHttpClient();
    private final Map<String, String> cookies = new LinkedHashMap<>();

    @LocalServerPort
    private int port;

    @Test
    void loginSetsHttpOnlySameSiteCookieAndLogoutInvalidatesIt() throws Exception {
        String credentials = "{\"email\":\"user-%s@example.rs\",\"password\":\"correct horse 1\"}"
                .formatted(UUID.randomUUID());
        assertThat(send("GET", "/api/auth/csrf", null).statusCode()).isEqualTo(204);
        assertThat(cookies).containsKey("XSRF-TOKEN");
        assertThat(send("POST", "/api/auth/register", credentials).statusCode()).isEqualTo(201);

        HttpResponse<String> login = send("POST", "/api/auth/login", credentials);
        assertThat(login.statusCode()).isEqualTo(200);
        String sessionCookie = setCookie(login, "JSESSIONID");
        assertThat(sessionCookie).contains("HttpOnly").contains("SameSite=Lax");
        assertThat(cookies).doesNotContainKey("XSRF-TOKEN");

        assertThat(send("GET", "/test/session-timeout", null).body()).isEqualTo("3600");
        assertThat(send("GET", "/api/auth/me", null).statusCode()).isEqualTo(200);
        String oldSession = cookies.get("JSESSIONID");

        send("GET", "/api/auth/csrf", null);
        assertThat(send("POST", "/api/auth/logout", null).statusCode()).isEqualTo(204);

        cookies.put("JSESSIONID", oldSession);
        HttpResponse<String> me = send("GET", "/api/auth/me", null);
        assertThat(me.statusCode()).isEqualTo(401);
        assertThat(me.body()).contains("\"code\":401");
    }

    /** The PSP authenticates by HMAC: the webhook must not start a session (spa() still sets XSRF-TOKEN, harmless). */
    @Test
    void webhookStartsNoSession() throws Exception {
        TestWebhooks.Event event = TestWebhooks.event(UUID.randomUUID(), "SUCCESS", "100.00", "2027-01-18T16:31:00Z");
        byte[] body = event.json().getBytes(StandardCharsets.UTF_8);
        String ts = String.valueOf(Instant.now().getEpochSecond());
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + WebhookController.PATH))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .header("Content-Type", "application/json")
                .header("X-Event-Id", event.eventId())
                .header("X-Timestamp", ts)
                .header("X-Signature", TestWebhooks.sign(TestWebhooks.SECRET, ts, WebhookController.PATH, body))
                .build();

        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(404); // signature and body accepted on the real server
        assertThat(response.headers().allValues("Set-Cookie")).noneMatch(cookie -> cookie.startsWith("JSESSIONID="));
    }

    private HttpResponse<String> send(String method, String path, String json) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, json == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json));
        if (json != null) {
            request.header("Content-Type", "application/json");
        }
        if (!cookies.isEmpty()) {
            request.header("Cookie", cookies.entrySet().stream()
                    .map(cookie -> cookie.getKey() + "=" + cookie.getValue())
                    .collect(Collectors.joining("; ")));
        }
        if (cookies.containsKey("XSRF-TOKEN")) {
            request.header("X-XSRF-TOKEN", cookies.get("XSRF-TOKEN"));
        }
        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        for (String header : response.headers().allValues("Set-Cookie")) {
            String[] pair = header.split(";", 2)[0].split("=", 2);
            if (pair[1].isEmpty() || header.contains("Max-Age=0")) {
                cookies.remove(pair[0]);
            } else {
                cookies.put(pair[0], pair[1]);
            }
        }
        return response;
    }

    private static String setCookie(HttpResponse<String> response, String name) {
        List<String> headers = response.headers().allValues("Set-Cookie");
        return headers.stream().filter(header -> header.startsWith(name + "=")).findFirst().orElseThrow();
    }

    @RestController
    static class SessionProbeController {
        @GetMapping("/test/session-timeout")
        int sessionTimeout(HttpServletRequest request) {
            return request.getSession().getMaxInactiveInterval();
        }
    }
}
