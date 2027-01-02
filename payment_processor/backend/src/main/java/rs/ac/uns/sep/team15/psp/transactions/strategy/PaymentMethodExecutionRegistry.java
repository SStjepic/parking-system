package rs.ac.uns.sep.team15.psp.transactions.strategy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.transactions.exception.TransactionException;

@Component
public class PaymentMethodExecutionRegistry {

    private final Map<PaymentMethodCode, PaymentMethodExecutionStrategy> strategies;

    public PaymentMethodExecutionRegistry(List<PaymentMethodExecutionStrategy> registeredStrategies) {
        Map<PaymentMethodCode, PaymentMethodExecutionStrategy> indexed = new HashMap<>();
        for (PaymentMethodExecutionStrategy strategy : registeredStrategies) {
            if (strategy.supportedMethods().isEmpty()) {
                throw new IllegalStateException("Payment strategy must support at least one method");
            }
            for (PaymentMethodCode method : strategy.supportedMethods()) {
                PaymentMethodExecutionStrategy previous = indexed.putIfAbsent(method, strategy);
                if (previous != null) {
                    throw new IllegalStateException("Multiple payment strategies support " + method);
                }
            }
        }
        strategies = Map.copyOf(indexed);
    }

    public PaymentMethodExecutionStrategy get(PaymentMethodCode method) {
        PaymentMethodExecutionStrategy strategy = strategies.get(method);
        if (strategy == null) {
            throw TransactionException.methodNotAvailable();
        }
        return strategy;
    }
}
