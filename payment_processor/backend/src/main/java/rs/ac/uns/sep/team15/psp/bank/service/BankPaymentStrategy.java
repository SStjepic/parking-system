package rs.ac.uns.sep.team15.psp.bank.service;

import java.util.Set;

import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.bank.client.BankPaymentClient;
import rs.ac.uns.sep.team15.psp.bank.dto.BankInitResponse;
import rs.ac.uns.sep.team15.psp.bank.exception.BankRejectedException;
import rs.ac.uns.sep.team15.psp.bank.exception.BankUnavailableException;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.transactions.dto.SelectMethodResponse;
import rs.ac.uns.sep.team15.psp.transactions.exception.TransactionException;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import rs.ac.uns.sep.team15.psp.transactions.strategy.PaymentMethodExecutionStrategy;

@Service
@RequiredArgsConstructor
@Slf4j
public class BankPaymentStrategy implements PaymentMethodExecutionStrategy {

    private static final Set<PaymentMethodCode> BANK_METHODS =
            Set.of(PaymentMethodCode.CARD, PaymentMethodCode.QR);

    private final BankPaymentInitializer initializer;
    private final BankPaymentClient bankPaymentClient;

    @Override
    public Set<PaymentMethodCode> supportedMethods() {
        return BANK_METHODS;
    }

    @Override
    public SelectMethodResponse begin(String token, PaymentMethodCode method) {
        if (!BANK_METHODS.contains(method)) {
            throw TransactionException.methodNotAvailable();
        }

        BankPaymentSession session = initializer.begin(token, method);
        if (!session.needsBankCall()) {
            return new SelectMethodResponse(TransactionStatus.PENDING, session.method(), session.redirectUrl());
        }

        try {
            BankInitResponse form = bankPaymentClient.createPayment(session.request());
            String redirectUrl = initializer.complete(session.transactionId(), form);
            return new SelectMethodResponse(TransactionStatus.PENDING, session.method(), redirectUrl);
        } catch (BankRejectedException exception) {
            log.warn("Bank rejected payment for transaction {}: {}", session.transactionId(), exception.getMessage());
            initializer.failRejected(session.transactionId());
            throw TransactionException.paymentProviderRejected();
        } catch (BankUnavailableException exception) {
            log.warn("Bank unavailable for transaction {}: {}", session.transactionId(), exception.getMessage());
            throw TransactionException.paymentProviderUnavailable();
        }
    }
}
