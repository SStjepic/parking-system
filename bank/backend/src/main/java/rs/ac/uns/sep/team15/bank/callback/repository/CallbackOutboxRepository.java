package rs.ac.uns.sep.team15.bank.callback.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.ac.uns.sep.team15.bank.callback.model.CallbackOutbox;

import java.util.UUID;

public interface CallbackOutboxRepository extends JpaRepository<CallbackOutbox, UUID> {}

