package rs.ac.uns.sep.team15.psp.paypal.service;

import java.util.Set;

import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.transactions.dto.SelectMethodResponse;
import rs.ac.uns.sep.team15.psp.transactions.exception.TransactionException;
import rs.ac.uns.sep.team15.psp.transactions.strategy.PaymentMethodExecutionStrategy;

@Service
@RequiredArgsConstructor
public class PayPalPaymentStrategy implements PaymentMethodExecutionStrategy {

    private static final Set<PaymentMethodCode> METHODS = Set.of(PaymentMethodCode.PAYPAL);

    private final PayPalPaymentService paymentService;

    @Override
    public Set<PaymentMethodCode> supportedMethods() {
        return METHODS;
    }

    @Override
    public SelectMethodResponse begin(String token, PaymentMethodCode method) {
        if (!METHODS.contains(method)) {
            throw TransactionException.methodNotAvailable();
        }
        return paymentService.begin(token);
    }
}
