package rs.ac.uns.sep.team15.bank.payment;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, UUID> {

    Optional<BankTransaction> findByPaymentId(String paymentId);

    Optional<BankTransaction> findByGlobalTransactionId(String globalTransactionId);

    Optional<BankTransaction> findByMerchantIdAndStanAndPspTimestamp(
            UUID merchantId, String stan, Instant pspTimestamp);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankTransaction t set t.used = true, t.version = t.version + 1, t.updatedAt = :now "
            + "where t.id = :id and t.used = false and t.status = :created and t.expiresAt > :now")
    int claimAttempt(@Param("id") UUID id, @Param("now") Instant now, @Param("created") BankTransactionStatus created);
}