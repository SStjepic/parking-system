package rs.ac.uns.sep.team15.psp.integration;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MerchantIntegrationRepository extends JpaRepository<MerchantIntegration, UUID> {

    Optional<MerchantIntegration> findByApiKeyHash(String apiKeyHash);

    // Single conditional UPDATE: no row lock held for long, and no write at all if recently updated.
    @Modifying
    @Transactional
    @Query("""
           update MerchantIntegration i
           set i.apiKeyLastUsedAt = :now
           where i.merchantId = :merchantId
             and (i.apiKeyLastUsedAt is null or i.apiKeyLastUsedAt < :threshold)
           """)
    int touchApiKeyLastUsed(@Param("merchantId") UUID merchantId,
                            @Param("now") Instant now,
                            @Param("threshold") Instant threshold);
}