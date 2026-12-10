package rs.ac.uns.sep.team15.bank.account.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.ac.uns.sep.team15.bank.account.model.Account;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    Optional<Account> findByAccountNumber(String accountNumber);

    boolean existsByAccountNumber(String accountNumber);

    List<Account> findByCustomerId(UUID customerId);

    List<Account> findByCustomerIdInOrderByAccountNumberAsc(Collection<UUID> customerIds);

    Optional<Account> findByIdAndCustomerId(UUID id, UUID customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") UUID id);

    @Modifying(flushAutomatically = true)
    @Query("update Account a set a.reservedBalance = a.reservedBalance + :amount, a.version = a.version + 1 "
            + "where a.id = :id and a.currency = 'RSD' and a.balance - a.reservedBalance >= :amount")
    int reserve(@Param("id") UUID id, @Param("amount") BigDecimal amount);


    @Modifying(flushAutomatically = true)
    @Query("update Account a set a.reservedBalance = a.reservedBalance - :amount, a.version = a.version + 1 "
            + "where a.id = :id and a.reservedBalance >= :amount")
    int release(@Param("id") UUID id, @Param("amount") BigDecimal amount);
}