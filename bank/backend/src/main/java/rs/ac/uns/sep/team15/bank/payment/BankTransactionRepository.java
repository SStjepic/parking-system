package rs.ac.uns.sep.team15.bank.payment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, UUID> {
    Optional<BankTransaction> findByPaymentId(String paymentId);
    Optional<BankTransaction> findByGlobalTransactionId(String globalTransactionId);
    Optional<BankTransaction> findByMerchantIdAndStanAndPspTimestamp(
            UUID merchantId, String stan, Instant pspTimestamp);
}
