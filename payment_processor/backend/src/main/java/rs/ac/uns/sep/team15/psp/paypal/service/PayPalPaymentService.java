package rs.ac.uns.sep.team15.psp.paypal.service;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.psp.bank.exception.BankRejectedException;
import rs.ac.uns.sep.team15.psp.bank.exception.BankUnavailableException;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalAmount;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalCaptureResult;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalClient;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalOrderRequest;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalOrderRequest.ExperienceContext;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalOrderRequest.PayPal;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalOrderRequest.PaymentSource;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalOrderRequest.PurchaseUnit;
import rs.ac.uns.sep.team15.psp.paypal.client.PayPalOrderResult;
import rs.ac.uns.sep.team15.psp.paypal.exception.PayPalRejectedException;
import rs.ac.uns.sep.team15.psp.paypal.exception.PayPalUnavailableException;
import rs.ac.uns.sep.team15.psp.paypal.model.PayPalCurrencyQuote;
import rs.ac.uns.sep.team15.psp.transactions.dto.SelectMethodResponse;
import rs.ac.uns.sep.team15.psp.transactions.exception.TransactionException;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;

@Service
@Slf4j
public class PayPalPaymentService {

    private final PayPalPaymentInitializer initializer;
    private final PayPalCurrencyConverter currencyConverter;
    private final PayPalClient paypalClient;
    private final String frontendBaseUrl;

    public PayPalPaymentService(PayPalPaymentInitializer initializer,
                                PayPalCurrencyConverter currencyConverter,
                                PayPalClient paypalClient,
                                @Value("${psp.frontend-base-url}") String frontendBaseUrl) {
        this.initializer = initializer;
        this.currencyConverter = currencyConverter;
        this.paypalClient = paypalClient;
        this.frontendBaseUrl = frontendBaseUrl;
    }

    public SelectMethodResponse begin(String paymentToken) {
        PayPalPaymentSession session = initializer.begin(paymentToken);
        if (session.hasOrder()) {
            return response(session);
        }
        if (!session.hasQuote()) {
            PayPalCurrencyQuote quote;
            try {
                quote = currencyConverter.quote(session.originalAmount(), session.originalCurrency());
            } catch (BankUnavailableException exception) {
                log.warn("Bank exchange rates unavailable for PayPal transaction {}", session.transactionId());
                throw TransactionException.paymentProviderUnavailable();
            } catch (BankRejectedException | PayPalRejectedException exception) {
                log.warn("Cannot prepare PayPal amount for transaction {}", session.transactionId());
                initializer.failProvider(session.transactionId());
                throw TransactionException.paymentProviderRejected();
            }
            session = initializer.storeQuote(session.transactionId(), quote);
        }

        PayPalOrderResult order;
        try {
            PayPalOrderRequest request = orderRequest(session);
            order = paypalClient.createOrder(session.credentials(), session.createRequestId(), request);
        } catch (PayPalUnavailableException exception) {
            log.warn("PayPal order creation outcome is unknown for transaction {}", session.transactionId());
            throw TransactionException.paymentProviderUnavailable();
        } catch (PayPalRejectedException exception) {
            log.warn("PayPal rejected order creation for transaction {}", session.transactionId());
            initializer.failProvider(session.transactionId());
            throw TransactionException.paymentProviderRejected();
        }

        return response(initializer.attachOrder(session.transactionId(), order.orderId(), order.approvalUrl()));
    }

    public void capture(String paymentToken, String paypalOrderId) {
        PayPalCaptureSession session = initializer.beginCapture(paymentToken, paypalOrderId);
        if (session.alreadyFinal()) {
            return;
        }

        PayPalCaptureResult result;
        try {
            result = paypalClient.captureOrder(session.credentials(), session.orderId(), session.captureRequestId(),
                    session.transactionReference(), session.quote().amount(), session.quote().currency());
        } catch (PayPalUnavailableException exception) {
            log.warn("PayPal capture outcome is unknown for transaction {}", session.transactionId());
            throw TransactionException.paymentProviderUnavailable();
        } catch (PayPalRejectedException exception) {
            log.warn("PayPal rejected or returned an invalid capture for transaction {}", session.transactionId());
            initializer.failProvider(session.transactionId());
            throw TransactionException.paymentProviderRejected();
        }
        initializer.completeCapture(session.transactionId(), result);
    }

    public void cancel(String paymentToken, String paypalOrderId) {
        TransactionStatus status = initializer.cancel(paymentToken, paypalOrderId);
        if (status == TransactionStatus.PENDING) {
            throw TransactionException.invalidState();
        }
    }

    private SelectMethodResponse response(PayPalPaymentSession session) {
        return new SelectMethodResponse(
                TransactionStatus.PENDING,
                PaymentMethodCode.PAYPAL,
                session.approvalUrl(),
                session.quote().amount(),
                session.quote().currency());
    }

    private PayPalOrderRequest orderRequest(PayPalPaymentSession session) {
        return new PayPalOrderRequest(
                "CAPTURE",
                List.of(new PurchaseUnit(
                        session.transactionId().toString(),
                        new PayPalAmount(session.quote().currency(), session.quote().amount().toPlainString()))),
                new PaymentSource(new PayPal(new ExperienceContext(
                        returnUrl(session.paymentToken()),
                        cancelUrl(session.paymentToken()),
                        "PAY_NOW"))));
    }

    private String returnUrl(String paymentToken) {
        return UriComponentsBuilder.fromUriString(frontendBaseUrl)
                .pathSegment("pay", paymentToken, "return")
                .build()
                .toUriString();
    }

    private String cancelUrl(String paymentToken) {
        return UriComponentsBuilder.fromUriString(frontendBaseUrl)
                .pathSegment("pay", paymentToken, "return")
                .queryParam("paypal", "cancel")
                .build()
                .toUriString();
    }
}
