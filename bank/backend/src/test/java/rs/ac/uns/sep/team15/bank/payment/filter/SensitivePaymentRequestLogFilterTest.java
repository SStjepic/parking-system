package rs.ac.uns.sep.team15.bank.payment.filter;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@ExtendWith(OutputCaptureExtension.class)
class SensitivePaymentRequestLogFilterTest {

    private static final String PAN = "4242424242424242";
    private static final String CVV = "123";

    private final SensitivePaymentRequestLogFilter filter = new SensitivePaymentRequestLogFilter();

    @Test
    void cardPaymentRequestLogsOnlySafeMetadata(CapturedOutput output) throws Exception {
        MockHttpServletRequest request = request("/api/bank/pay/payment-token/card");
        request.setQueryString("securityCode=" + CVV);
        request.setContent(("{\"pan\":\"" + PAN + "\",\"securityCode\":\"" + CVV + "\"}")
                .getBytes(StandardCharsets.UTF_8));
        request.addHeader("Authorization", "Bearer synthetic-secret-token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (incoming, outgoing) -> { });

        assertTrue(output.getOut().contains("card-payment"));
        assertFalse(output.getOut().contains(PAN));
        assertFalse(output.getOut().contains(CVV));
        assertFalse(output.getOut().contains("synthetic-secret-token"));
        assertFalse(output.getOut().contains("payment-token"));
    }

    @Test
    void issuanceResponseLogsNoOneTimeCardData(CapturedOutput output) throws Exception {
        MockHttpServletRequest request = request("/api/employee/accounts/account-id/cards");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (incoming, outgoing) ->
                outgoing.getWriter().write("{\"pan\":\"" + PAN + "\",\"cvv\":\"" + CVV + "\"}"));

        assertTrue(output.getOut().contains("card-issuance"));
        assertFalse(output.getOut().contains(PAN));
        assertFalse(output.getOut().contains(CVV));
        assertFalse(output.getOut().contains("account-id"));
    }

    private MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRequestURI(path);
        return request;
    }
}