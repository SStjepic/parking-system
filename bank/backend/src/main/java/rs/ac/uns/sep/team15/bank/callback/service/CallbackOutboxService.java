package rs.ac.uns.sep.team15.bank.callback.service;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import rs.ac.uns.sep.team15.bank.callback.model.CallbackOutbox;
import rs.ac.uns.sep.team15.bank.callback.model.OutboxStatus;
import rs.ac.uns.sep.team15.bank.callback.repository.CallbackOutboxRepository;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;


@Service
public class CallbackOutboxService {

    private final CallbackOutboxRepository outbox;
    private final Clock clock;

    public CallbackOutboxService(CallbackOutboxRepository outbox, Clock clock) {
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public CallbackOutbox enqueue(BankTransaction transaction) {
        String eventId = UUID.randomUUID().toString();
        CallbackOutbox event = new CallbackOutbox();
        event.setTransaction(transaction);
        event.setEventId(eventId);
        event.setPayload(CallbackPayloadFactory.build(eventId, transaction));
        event.setStatus(OutboxStatus.PENDING);
        event.setNextAttemptAt(clock.instant());
        return outbox.save(event);
    }
}