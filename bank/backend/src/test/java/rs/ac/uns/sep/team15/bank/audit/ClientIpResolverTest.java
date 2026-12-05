package rs.ac.uns.sep.team15.bank.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import rs.ac.uns.sep.team15.bank.audit.service.ClientIpResolver;

class ClientIpResolverTest {

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    private void bind(String remoteAddr, String forwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddr);
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @Test
    void usesRemoteAddressAndIgnoresForwardedHeaderByDefault() {
        bind("10.0.0.5", "203.0.113.7");
        assertEquals("10.0.0.5", new ClientIpResolver(false).resolve());
    }

    @Test
    void usesFirstForwardedAddressWhenTrusted() {
        bind("10.0.0.5", "203.0.113.7, 10.0.0.9");
        assertEquals("203.0.113.7", new ClientIpResolver(true).resolve());
    }

    @Test
    void fallsBackToRemoteAddressWhenHeaderMissing() {
        bind("10.0.0.5", null);
        assertEquals("10.0.0.5", new ClientIpResolver(true).resolve());
    }

    @Test
    void returnsNullOutsideOfRequest() {
        assertNull(new ClientIpResolver(false).resolve());
    }
}