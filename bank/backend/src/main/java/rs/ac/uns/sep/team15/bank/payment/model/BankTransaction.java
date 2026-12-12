package rs.ac.uns.sep.team15.bank.payment.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;

@Entity
@Table(name = "bank_transaction",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_tx_merchant_stan_ts",
                columnNames = {"merchant_id", "stan", "psp_timestamp"}))
@Getter @Setter @NoArgsConstructor
public class BankTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "merchant_id", nullable = false)
    private Merchant merchant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payee_account_id", nullable = false)
    private Account payeeAccount;

    @Column(name = "payee_tax_id", nullable = false, length = 9)
    private String payeeTaxId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payer_account_id")
    private Account payerAccount;

    @Column(nullable = false, length = 32)
    private String stan;

    @Column(name = "psp_timestamp", nullable = false)
    private Instant pspTimestamp;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BankPaymentMethod method;

    @Column(name = "payment_id", nullable = false, unique = true, length = 64)
    private String paymentId;

    @Column(name = "ips_reference", unique = true, length = 22)
    private String ipsReference;

    @Column(name = "ips_payload", length = 1024)
    private String ipsPayload;

    @Column(name = "ips_customer_id")
    private UUID ipsCustomerId;

    @Column(name = "ips_request_id", length = 100)
    private String ipsRequestId;

    @Column(name = "payment_url", nullable = false, length = 512)
    private String paymentUrl;

    @Column(name = "return_url", length = 512)
    private String returnUrl;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private boolean used;

    @Column(name = "amount_rsd", precision = 19, scale = 4)
    private BigDecimal amountRsd;

    @Column(name = "exchange_rate", precision = 19, scale = 8)
    private BigDecimal exchangeRate;

    @Column(name = "global_transaction_id", unique = true, length = 64)
    private String globalTransactionId;

    @Column(name = "acquirer_timestamp")
    private Instant acquirerTimestamp;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BankTransactionStatus status = BankTransactionStatus.CREATED;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_reason", length = 64)
    private FailureReason failureReason;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public void changeStatus(BankTransactionStatus next) {
        if (!status.canTransitionTo(next)) {
            throw new ConflictException("Illegal transition " + status + " -> " + next);
        }
        this.status = next;
    }

    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }
}
