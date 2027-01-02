package rs.ac.uns.sep.team15.psp.paypal.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;

@Entity
@Table(name = "paypal_payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayPalPayment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id", nullable = false, unique = true)
    private PspTransaction transaction;

    @Column(name = "paypal_order_id", unique = true, length = 36)
    private String paypalOrderId;

    @Column(name = "approval_url", length = 2048)
    private String approvalUrl;

    @Column(name = "provider_amount", precision = 19, scale = 2)
    private BigDecimal providerAmount;

    @Column(name = "provider_currency", length = 3)
    private String providerCurrency;

    @Column(name = "source_rate_to_rsd", precision = 19, scale = 8)
    private BigDecimal sourceRateToRsd;

    @Column(name = "target_rate_to_rsd", precision = 19, scale = 8)
    private BigDecimal targetRateToRsd;

    @Column(name = "create_request_id", nullable = false, unique = true, length = 108)
    private String createRequestId;

    @Column(name = "capture_request_id", nullable = false, unique = true, length = 108)
    private String captureRequestId;

    @Column(name = "capture_id", length = 64)
    private String captureId;

    @Column(name = "credentials_enc")
    private String credentialsEnc;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static PayPalPayment create(PspTransaction transaction, String credentialsEnc, Instant now) {
        PayPalPayment payment = new PayPalPayment();
        payment.transaction = transaction;
        payment.credentialsEnc = credentialsEnc;
        payment.createRequestId = UUID.randomUUID().toString();
        payment.captureRequestId = UUID.randomUUID().toString();
        payment.createdAt = now;
        payment.updatedAt = now;
        return payment;
    }

    public boolean hasQuote() {
        return providerAmount != null;
    }

    public boolean hasOrder() {
        return paypalOrderId != null;
    }

    public boolean isCancelled() {
        return cancelledAt != null;
    }

    public void attachQuote(PayPalCurrencyQuote quote, Instant now) {
        if (hasQuote()) {
            return;
        }
        providerAmount = quote.amount();
        providerCurrency = quote.currency();
        sourceRateToRsd = quote.sourceRateToRsd();
        targetRateToRsd = quote.targetRateToRsd();
        updatedAt = now;
    }

    public void attachOrder(String orderId, String approvalUrl, Instant now) {
        if (paypalOrderId != null) {
            if (!paypalOrderId.equals(orderId) || !this.approvalUrl.equals(approvalUrl)) {
                throw new IllegalStateException("PayPal returned a different order for the same request");
            }
            return;
        }
        paypalOrderId = orderId;
        this.approvalUrl = approvalUrl;
        updatedAt = now;
    }

    public void recordCapture(String captureId, Instant now) {
        if (this.captureId != null && !this.captureId.equals(captureId)) {
            throw new IllegalStateException("PayPal returned a different capture for the same order");
        }
        this.captureId = captureId;
        updatedAt = now;
    }

    public void discardCredentials(Instant now) {
        credentialsEnc = null;
        updatedAt = now;
    }

    public void markCancelled(Instant now) {
        if (cancelledAt == null) {
            cancelledAt = now;
        }
        discardCredentials(now);
    }
}
