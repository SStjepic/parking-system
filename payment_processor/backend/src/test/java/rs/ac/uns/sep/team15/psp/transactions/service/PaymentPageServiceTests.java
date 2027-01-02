package rs.ac.uns.sep.team15.psp.transactions.service;

import java.time.Clock;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodRepository;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodService;
import rs.ac.uns.sep.team15.psp.transactions.dto.SelectMethodResponse;
import rs.ac.uns.sep.team15.psp.transactions.mapper.TransactionMapper;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.repository.PspTransactionRepository;
import rs.ac.uns.sep.team15.psp.transactions.strategy.PaymentMethodExecutionRegistry;
import rs.ac.uns.sep.team15.psp.transactions.strategy.PaymentMethodExecutionStrategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentPageServiceTests {

    @Test
    void dispatchesTheRequestedCodeThroughTheExecutionRegistry() {
        String token = "payment-token";
        PaymentMethodCode method = PaymentMethodCode.of("CRYPTO");
        SelectMethodResponse expected = new SelectMethodResponse(TransactionStatus.PENDING, method, "https://provider");
        PaymentMethodExecutionRegistry registry = mock(PaymentMethodExecutionRegistry.class);
        PaymentMethodExecutionStrategy strategy = mock(PaymentMethodExecutionStrategy.class);
        when(registry.get(method)).thenReturn(strategy);
        when(strategy.begin(token, method)).thenReturn(expected);

        PaymentPageService service = new PaymentPageService(
                mock(PspTransactionRepository.class),
                mock(MerchantRepository.class),
                mock(PaymentMethodRepository.class),
                mock(PaymentMethodService.class),
                registry,
                mock(ReturnUrlResolver.class),
                mock(TransactionMapper.class),
                Clock.systemUTC());

        assertThat(service.selectMethod(token, method)).isSameAs(expected);
        verify(registry).get(method);
        verify(strategy).begin(token, method);
    }
}
