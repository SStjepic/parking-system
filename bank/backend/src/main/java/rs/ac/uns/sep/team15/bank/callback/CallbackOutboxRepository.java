package rs.ac.uns.sep.team15.bank.callback;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CallbackOutboxRepository extends JpaRepository<CallbackOutbox, UUID> {}

