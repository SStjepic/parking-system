package rs.ac.uns.sep.team15.psp.transactions.model;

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

/** Append-only audit trail of every status change (PCI DSS req. 10). */
@Entity
@Table(name = "transaction_status_history")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TransactionStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "transaction_id", nullable = false)
    private UUID transactionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "old_status", length = 16)
    private TransactionStatus oldStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", nullable = false, length = 16)
    private TransactionStatus newStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private StatusChangeSource source;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public TransactionStatusHistory(UUID transactionId, TransactionStatus oldStatus,
                                    TransactionStatus newStatus, StatusChangeSource source,
                                    Instant createdAt) {
        this.transactionId = transactionId;
        this.oldStatus = oldStatus;
        this.newStatus = newStatus;
        this.source = source;
        this.createdAt = createdAt;
    }
}