package rs.ac.uns.sep.team15.psp.transactions.strategy;

import java.util.Set;

import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.transactions.dto.SelectMethodResponse;

public interface PaymentMethodExecutionStrategy {

    Set<PaymentMethodCode> supportedMethods();

    SelectMethodResponse begin(String paymentToken, PaymentMethodCode method);
}
