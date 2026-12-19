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

    @Query("""
           select m.code from MerchantPaymentMethod mp
           join PaymentMethod m on m.id = mp.methodId
           where mp.merchantId = :merchantId
             and mp.status = :status
             and m.enabledGlobally = true
           """)
    List<PaymentMethodCode> findAvailableCodes(@Param("merchantId") UUID merchantId,
                                               @Param("status") MerchantMethodStatus status);
}
