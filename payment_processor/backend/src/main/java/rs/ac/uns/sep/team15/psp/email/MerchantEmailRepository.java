package rs.ac.uns.sep.team15.psp.email;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;

public interface MerchantEmailRepository extends JpaRepository<MerchantEmail, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("""
           select email from MerchantEmail email
           where email.status = :status and email.nextAttemptAt <= :now
           order by email.nextAttemptAt
           """)
    List<MerchantEmail> findDueForUpdate(@Param("status") MerchantEmailStatus status,
                                         @Param("now") Instant now,
                                         Pageable pageable);
}