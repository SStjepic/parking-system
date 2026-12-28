package rs.ac.uns.sep.team15.psp.transactions.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;

public interface PspTransactionRepository extends JpaRepository<PspTransaction, UUID> {

    Optional<PspTransaction> findByMerchantIdAndMerchantOrderId(UUID merchantId, String merchantOrderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PspTransaction t where t.merchantId = :merchantId and t.merchantOrderId = :merchantOrderId")
    Optional<PspTransaction> findByMerchantIdAndMerchantOrderIdForUpdate(
            @Param("merchantId") UUID merchantId, @Param("merchantOrderId") String merchantOrderId);

    Optional<PspTransaction> findByPaymentToken(String paymentToken);

    /** Row lock: two parallel requests for the same payment are handled one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PspTransaction t where t.paymentToken = :token")
    Optional<PspTransaction> findByPaymentTokenForUpdate(@Param("token") String token);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PspTransaction t where t.id = :id")
    Optional<PspTransaction> findByIdForUpdate(@Param("id") UUID id);
}