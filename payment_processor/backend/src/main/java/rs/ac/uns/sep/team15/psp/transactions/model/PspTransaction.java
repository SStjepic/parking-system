package rs.ac.uns.sep.team15.psp.transactions.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCodeJpaConverter;

@Entity
@Table(name = "transactions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PspTransaction {

    /** Also the "pspTransactionId" exposed to merchants. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Column(name = "merchant_order_id", nullable = false, length = 64)
    private String merchantOrderId;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "merchant_timestamp", nullable = false)
    private Instant merchantTimestamp;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TransactionStatus status;

    @Convert(converter = PaymentMethodCodeJpaConverter.class)
    @Column(name = "payment_method", length = 16)
    private PaymentMethodCode paymentMethod;

    /** Random value in the payment URL. It carries no data; it is only looked up in the database. */
    @Column(name = "payment_token", nullable = false, unique = true, length = 64)
    private String paymentToken;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static PspTransaction create(UUID merchantId, String merchantOrderId, BigDecimal amount,
                                        String currency, Instant merchantTimestamp,
                                        String paymentToken, Instant expiresAt, Instant now) {
        PspTransaction t = new PspTransaction();
        t.merchantId = merchantId;
        t.merchantOrderId = merchantOrderId;
        t.amount = amount;
        t.currency = currency;
        t.merchantTimestamp = merchantTimestamp;
        t.status = TransactionStatus.CREATED;
        t.paymentToken = paymentToken;
        t.expiresAt = expiresAt;
        t.createdAt = now;
        t.updatedAt = now;
        return t;
    }

    /** Amounts are compared by numeric value, so 300 and 300.00 are equal. */
    public boolean hasSameAmountAs(BigDecimal otherAmount, String otherCurrency) {
        return currency.equals(otherCurrency) && amount.compareTo(otherAmount) == 0;
    }

    /**
     * A CREATED transaction whose payment window has passed counts as EXPIRED even before
     * the expiry job has persisted it. Reads use this so the buyer never sees a stale state.
     */
    public TransactionStatus effectiveStatus(Instant now) {
        return status == TransactionStatus.CREATED && !now.isBefore(expiresAt)
                ? TransactionStatus.EXPIRED
                : status;
    }

    public void selectMethod(PaymentMethodCode method, Instant now) {
        moveTo(TransactionStatus.PENDING, now);
        this.paymentMethod = method;
    }

    public void changeStatus(TransactionStatus next, Instant now) {
        if (!status.canTransitionTo(next)) {
            throw new IllegalStateException("Illegal transition " + status + " -> " + next);
        }
        this.status = next;
        this.updatedAt = now;
    }

    public void moveTo(TransactionStatus next, Instant now) {
        if (!status.canTransitionTo(next)) {
            throw new IllegalStateException("Illegal transition " + status + " -> " + next);
        }
        this.status = next;
        this.updatedAt = now;
    }
    /** The only allowed move out of a failed state: a payment provider confirms funds after failure was reported. */
    public void confirmLatePayment(Instant now) {
        if (status != TransactionStatus.FAILED && status != TransactionStatus.ERROR
                && status != TransactionStatus.EXPIRED) {
            throw new IllegalStateException("Not a failed transaction: " + status);
        }
        this.status = TransactionStatus.SUCCESS;
        this.updatedAt = now;
    }
}