package rs.ac.uns.sep.team15.psp.transactions.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import rs.ac.uns.sep.team15.psp.paypal.service.PayPalPaymentService;
import rs.ac.uns.sep.team15.psp.transactions.dto.PaymentStatusResponse;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.service.PaymentPageService;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PublicPayPalControllerTests {

    private static final String TOKEN = "unguessable-payment-token";
    private static final String ORDER_ID = "5O190127TN364715T";

    private final PayPalPaymentService payPalPayments = mock(PayPalPaymentService.class);
    private final PaymentPageService paymentPages = mock(PaymentPageService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new PublicPaymentController(paymentPages, payPalPayments)).build();

    @Test
    void returnEndpointCapturesThenReportsTheStoredPaymentStatus() throws Exception {
        when(paymentPages.getStatus(TOKEN))
                .thenReturn(new PaymentStatusResponse(TransactionStatus.SUCCESS, true, null));

        mvc.perform(post("/api/pay/{token}/paypal/return", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"5O190127TN364715T"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.finished").value(true));

        verify(payPalPayments).capture(TOKEN, ORDER_ID);
    }

    @Test
    void cancelEndpointSettlesBuyerCancellationAndReturnsFinalStatus() throws Exception {
        when(paymentPages.getStatus(TOKEN))
                .thenReturn(new PaymentStatusResponse(TransactionStatus.FAILED, true, null));

        mvc.perform(post("/api/pay/{token}/paypal/cancel", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"5O190127TN364715T"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.finished").value(true));

        verify(payPalPayments).cancel(TOKEN, ORDER_ID);
    }
}
