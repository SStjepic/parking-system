package rs.ac.uns.sep.team15.bank.callback.transport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

class HttpCallbackTransportTest {

    private HttpServer server;
    private final AtomicReference<String> receivedBody = new AtomicReference<>();
    private final AtomicReference<String> receivedEventId = new AtomicReference<>();
    private final AtomicReference<String> receivedMethod = new AtomicReference<>();
    private volatile int responseStatus = 200;
    private volatile String redirectTo;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/bank/callback", exchange -> {
            receivedMethod.set(exchange.getRequestMethod());
            receivedEventId.set(exchange.getRequestHeaders().getFirst("X-Event-Id"));
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (redirectTo != null) {
                exchange.getResponseHeaders().add("Location", redirectTo);
                exchange.sendResponseHeaders(302, -1);
            } else {
                exchange.sendResponseHeaders(responseStatus, -1);
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/api/bank/callback";
    }

    private Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        headers.put("X-Event-Id", "evt-1");
        return headers;
    }

    @Test
    void postsTheBodyAndHeadersAndReturnsTheStatus() throws IOException {
        int status = new HttpCallbackTransport(2000).post(url(), headers(), "{\"a\":1}");

        assertEquals(200, status);
        assertEquals("POST", receivedMethod.get());
        assertEquals("{\"a\":1}", receivedBody.get());
        assertEquals("evt-1", receivedEventId.get());
    }

    @Test
    void errorStatusesAreReturnedNotThrown() throws IOException {
        responseStatus = 503;
        assertEquals(503, new HttpCallbackTransport(2000).post(url(), headers(), "{}"));
    }

    @Test
    void redirectsAreNotFollowed() throws IOException {
        redirectTo = "http://127.0.0.1:1/elsewhere";
        assertEquals(302, new HttpCallbackTransport(2000).post(url(), headers(), "{}"));
    }

    @Test
    void anUnreachableServerIsAnIoException() {
        server.stop(0);
        assertThrows(IOException.class, () -> new HttpCallbackTransport(500).post(url(), headers(), "{}"));
    }
}