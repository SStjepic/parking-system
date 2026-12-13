package rs.ac.uns.sep.team15.bank.account.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.sep.team15.bank.account.model.AccountDeposit;

public interface AccountDepositRepository extends JpaRepository<AccountDeposit, UUID> {

    Optional<AccountDeposit> findByIdempotencyKey(UUID idempotencyKey);

    long countByAccountId(UUID accountId);
}