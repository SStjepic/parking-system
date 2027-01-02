package rs.ac.uns.sep.team15.psp.paypal.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import rs.ac.uns.sep.team15.psp.paypal.model.PayPalPayment;

public interface PayPalPaymentRepository extends JpaRepository<PayPalPayment, UUID> {

    Optional<PayPalPayment> findByTransaction_Id(UUID transactionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PayPalPayment p where p.transaction.id = :transactionId")
    Optional<PayPalPayment> findByTransactionIdForUpdate(@Param("transactionId") UUID transactionId);
}
