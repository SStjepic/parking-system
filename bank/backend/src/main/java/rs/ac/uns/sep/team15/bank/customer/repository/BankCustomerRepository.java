package rs.ac.uns.sep.team15.bank.customer.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;

public interface BankCustomerRepository extends JpaRepository<BankCustomer, UUID> {

    Optional<BankCustomer> findByEmail(String email);

    Optional<BankCustomer> findByJmbgHash(String jmbgHash);

    Optional<BankCustomer> findByTaxId(String taxId);

    boolean existsByTaxId(String taxId);

    @Query("select c from BankCustomer c where "
            + "(:query = '' or lower(c.fullName) like lower(concat('%', :query, '%')) "
            + "or lower(c.email) like lower(concat('%', :query, '%'))) "
            + "and (:type is null or c.customerType = :type)")
    Page<BankCustomer> searchDirectory(@Param("query") String query, @Param("type") CustomerType type,
                                       Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankCustomer c set c.failedLoginAttempts = c.failedLoginAttempts + 1, "
            + "c.version = c.version + 1 where c.id = :id")
    int incrementFailedLoginAttempts(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankCustomer c set c.lockedUntil = :until, c.failedLoginAttempts = 0, "
            + "c.version = c.version + 1 where c.id = :id")
    int lockForLogin(@Param("id") UUID id, @Param("until") Instant until);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankCustomer c set c.failedLoginAttempts = 0, c.lockedUntil = null, "
            + "c.lastLoginAt = :now, c.version = c.version + 1 where c.id = :id")
    int recordLoginSuccess(@Param("id") UUID id, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankCustomer c set c.totpSecretCiphertext = :ciphertext, c.lastTotpStep = null, "
            + "c.version = c.version + 1 where c.id = :id and c.mfaEnabled = false and c.active = true")
    int storeTotpSecret(@Param("id") UUID id, @Param("ciphertext") String ciphertext);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankCustomer c set c.mfaEnabled = true, c.lastTotpStep = :step, c.mfaFailedAttempts = 0, "
            + "c.version = c.version + 1 where c.id = :id and c.active = true and c.mfaEnabled = false "
            + "and c.totpSecretCiphertext = :ciphertext and (c.lastTotpStep is null or c.lastTotpStep < :step)")
    int confirmMfa(@Param("id") UUID id, @Param("step") long step, @Param("ciphertext") String ciphertext);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankCustomer c set c.lastTotpStep = :step, c.mfaFailedAttempts = 0, "
            + "c.version = c.version + 1 where c.id = :id and c.active = true and c.mfaEnabled = true "
            + "and (c.lastTotpStep is null or c.lastTotpStep < :step)")
    int acceptTotpStep(@Param("id") UUID id, @Param("step") long step);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankCustomer c set c.mfaFailedAttempts = c.mfaFailedAttempts + 1, "
            + "c.version = c.version + 1 where c.id = :id")
    int incrementMfaFailedAttempts(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankCustomer c set c.lockedUntil = :until, c.mfaFailedAttempts = 0, "
            + "c.version = c.version + 1 where c.id = :id")
    int lockForMfa(@Param("id") UUID id, @Param("until") Instant until);
}