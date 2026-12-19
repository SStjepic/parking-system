package rs.ac.uns.sep.team15.psp.payment;

import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.psp.auth.AuthenticatedUser;
import rs.ac.uns.sep.team15.psp.payment.dto.ConfigurePaymentMethodRequest;
import rs.ac.uns.sep.team15.psp.payment.dto.SetMethodStatusRequest;
import rs.ac.uns.sep.team15.psp.user.PspRole;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MerchantPaymentMethodControllerTests {

    @Test
    void passesAuthenticatedUserEmailToPaymentMethodService() {
        PaymentMethodService service = mock(PaymentMethodService.class);
        MerchantPaymentMethodController controller = new MerchantPaymentMethodController(service);
        String email = "merchant@example.com";
        String ipAddress = "192.0.2.10";
        AuthenticatedUser user = new AuthenticatedUser(UUID.randomUUID(), email, PspRole.MERCHANT, false);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn(ipAddress);

        controller.list(user);
        controller.configure(PaymentMethodCode.CARD,
                new ConfigurePaymentMethodRequest(Map.of("accountNumber", "160-0000000012345-12"), true),
                user, request);
        controller.setStatus(PaymentMethodCode.CARD, new SetMethodStatusRequest(false), user, request);

        verify(service).list(email);
        verify(service).configure(email, PaymentMethodCode.CARD,
                Map.of("accountNumber", "160-0000000012345-12"), true, ipAddress);
        verify(service).setActive(email, PaymentMethodCode.CARD, false, ipAddress);
    }
}