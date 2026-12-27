package rs.ac.uns.sep.team15.psp.bank.model;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** One processed bank callback. The primary key is the bank's eventId, which makes processing idempotent. */
@Entity
@Table(name = "bank_callback_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BankCallbackEvent {

    @Id
    @Column(name = "event_id", length = 128)
    private String eventId;

    @Column(name = "transaction_id", nullable = false)
    private UUID transactionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private CallbackOutcome outcome;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    public BankCallbackEvent(String eventId, UUID transactionId, CallbackOutcome outcome, Instant receivedAt) {
        this.eventId = eventId;
        this.transactionId = transactionId;
        this.outcome = outcome;
        this.receivedAt = receivedAt;
    }
}