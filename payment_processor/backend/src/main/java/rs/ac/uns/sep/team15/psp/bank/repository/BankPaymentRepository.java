package rs.ac.uns.sep.team15.psp.bank.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.sep.team15.psp.bank.model.BankPayment;

public interface BankPaymentRepository extends JpaRepository<BankPayment, UUID> {

    Optional<BankPayment> findByTransactionId(UUID transactionId);

    @Query("""
            select p from BankPayment p, PspTransaction t
            where t.id = p.transactionId and t.status = :status
              and (:firstBatch = true or p.id > :after)
            order by p.id
            """)
    List<BankPayment> findForStatusCheck(TransactionStatus status, boolean firstBatch, UUID after, Pageable page);

    Optional<BankPayment> findByStan(String stan);
}