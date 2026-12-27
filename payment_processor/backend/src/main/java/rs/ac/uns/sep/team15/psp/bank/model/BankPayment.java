package rs.ac.uns.sep.team15.psp.bank.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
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

/** The PSP's record of one payment at the bank. STAN + pspTimestamp never change after creation. */
@Entity
@Table(name = "bank_payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BankPayment {

    private static final int MAX_FAILURE_REASON = 64;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "transaction_id", nullable = false, unique = true)
    private UUID transactionId;

    @Column(nullable = false, unique = true, length = 32)
    private String stan;

    @Column(name = "psp_timestamp", nullable = false)
    private Instant pspTimestamp;

    @Column(name = "bank_payment_id", length = 128)
    private String bankPaymentId;

    @Column(name = "payment_url", length = 2048)
    private String paymentUrl;

    @Column(name = "bank_expires_at")
    private Instant bankExpiresAt;

    @Column(name = "amount_rsd", precision = 19, scale = 2)
    private BigDecimal amountRsd;

    @Column(name = "exchange_rate", precision = 19, scale = 8)
    private BigDecimal exchangeRate;

    @Enumerated(EnumType.STRING)
    @Column(name = "bank_status", length = 16)
    private BankPaymentStatus bankStatus;

    @Column(name = "global_transaction_id", length = 128)
    private String globalTransactionId;

    @Column(name = "acquirer_timestamp")
    private Instant acquirerTimestamp;

    @Column(name = "failure_reason", length = MAX_FAILURE_REASON)
    private String failureReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static BankPayment create(UUID transactionId, String stan, Instant pspTimestamp, Instant now) {
        BankPayment p = new BankPayment();
        p.transactionId = transactionId;
        p.stan = stan;
        p.pspTimestamp = pspTimestamp;
        p.createdAt = now;
        p.updatedAt = now;
        return p;
    }

    public boolean hasPaymentForm() {
        return paymentUrl != null;
    }

    public void attachForm(String bankPaymentId, String paymentUrl, Instant bankExpiresAt,
                           BigDecimal amountRsd, BigDecimal exchangeRate, Instant now) {
        this.bankPaymentId = bankPaymentId;
        this.paymentUrl = paymentUrl;
        this.bankExpiresAt = bankExpiresAt;
        this.amountRsd = amountRsd;
        this.exchangeRate = exchangeRate;
        this.bankStatus = BankPaymentStatus.CREATED;
        this.updatedAt = now;
    }

    public void applyCallback(BankPaymentStatus status, String globalTransactionId,
                              Instant acquirerTimestamp, String failureReason, Instant now) {
        if (this.bankStatus == BankPaymentStatus.REVERSED) {
            return;   // final: a late or duplicate event must never undo a reversal
        }
        this.bankStatus = status;
        if (globalTransactionId != null) {
            this.globalTransactionId = globalTransactionId;
        }
        if (acquirerTimestamp != null) {
            this.acquirerTimestamp = acquirerTimestamp;
        }
        this.failureReason = failureReason == null
                ? null
                : failureReason.substring(0, Math.min(failureReason.length(), MAX_FAILURE_REASON));
        this.updatedAt = now;
    }
}