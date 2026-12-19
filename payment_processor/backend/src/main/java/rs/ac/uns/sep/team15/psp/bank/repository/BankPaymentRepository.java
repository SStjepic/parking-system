package rs.ac.uns.sep.team15.psp.bank.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.sep.team15.psp.bank.model.BankPayment;

public interface BankPaymentRepository extends JpaRepository<BankPayment, UUID> {

    Optional<BankPayment> findByTransactionId(UUID transactionId);

    Optional<BankPayment> findByStan(String stan);
}