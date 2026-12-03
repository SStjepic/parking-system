package rs.ac.uns.sep.team15.bank.merchant.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;

import java.util.Optional;
import java.util.UUID;

public interface MerchantRepository extends JpaRepository<Merchant, UUID> {
    Optional<Merchant> findByPspMerchantId(String pspMerchantId);
}
