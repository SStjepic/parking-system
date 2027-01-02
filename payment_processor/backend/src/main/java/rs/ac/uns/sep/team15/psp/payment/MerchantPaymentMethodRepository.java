package rs.ac.uns.sep.team15.psp.payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MerchantPaymentMethodRepository extends JpaRepository<MerchantPaymentMethod, UUID> {

    List<MerchantPaymentMethod> findByMerchantId(UUID merchantId);

    Optional<MerchantPaymentMethod> findByMerchantIdAndMethodId(UUID merchantId, UUID methodId);

    long countByMerchantIdAndStatus(UUID merchantId, MerchantMethodStatus status);

    @Query(value = """
            select m.code
            from merchant_payment_methods mp
            join payment_methods m on m.id = mp.method_id
            where mp.merchant_id = :merchantId
              and mp.status = :status
              and m.enabled_globally = true
            """, nativeQuery = true)
    List<String> findAvailableCodeValues(@Param("merchantId") UUID merchantId,
                                         @Param("status") String status);
}
