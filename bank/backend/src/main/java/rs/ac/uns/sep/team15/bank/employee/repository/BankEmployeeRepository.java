package rs.ac.uns.sep.team15.bank.employee.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;

public interface BankEmployeeRepository extends JpaRepository<BankEmployee, UUID> {

    Optional<BankEmployee> findByEmail(String email);

    List<BankEmployee> findAllByOrderByEmailAsc();

    boolean existsByEmail(String email);

    boolean existsByJmbgHash(String jmbgHash);

    boolean existsByRole(EmployeeRole role);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankEmployee e set e.failedLoginAttempts = e.failedLoginAttempts + 1, "
            + "e.version = e.version + 1 where e.id = :id")
    int incrementFailedAttempts(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankEmployee e set e.lockedUntil = :until, e.failedLoginAttempts = 0, "
            + "e.version = e.version + 1 where e.id = :id")
    int lock(@Param("id") UUID id, @Param("until") Instant until);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankEmployee e set e.failedLoginAttempts = 0, e.lockedUntil = null, e.lastLoginAt = :now, "
            + "e.version = e.version + 1 where e.id = :id")
    int recordSuccess(@Param("id") UUID id, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankEmployee e set e.totpSecretCiphertext = :ciphertext, e.lastTotpStep = null, "
            + "e.version = e.version + 1 where e.id = :id and e.mfaEnabled = false")
    int storeTotpSecret(@Param("id") UUID id, @Param("ciphertext") String ciphertext);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankEmployee e set e.mfaEnabled = true, e.lastTotpStep = :step, e.mfaFailedAttempts = 0, "
            + "e.version = e.version + 1 where e.id = :id and e.mfaEnabled = false "
            + "and e.totpSecretCiphertext = :ciphertext and (e.lastTotpStep is null or e.lastTotpStep < :step)")
    int confirmMfa(@Param("id") UUID id, @Param("step") long step, @Param("ciphertext") String ciphertext);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankEmployee e set e.lastTotpStep = :step, e.mfaFailedAttempts = 0, "
            + "e.version = e.version + 1 where e.id = :id and e.mfaEnabled = true "
            + "and (e.lastTotpStep is null or e.lastTotpStep < :step)")
    int acceptTotpStep(@Param("id") UUID id, @Param("step") long step);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankEmployee e set e.mfaFailedAttempts = e.mfaFailedAttempts + 1, "
            + "e.version = e.version + 1 where e.id = :id")
    int incrementMfaFailures(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BankEmployee e set e.lockedUntil = :until, e.mfaFailedAttempts = 0, "
            + "e.version = e.version + 1 where e.id = :id")
    int lockForMfa(@Param("id") UUID id, @Param("until") Instant until);
}