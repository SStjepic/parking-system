package rs.ac.uns.sep.team15.psp.merchant;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MerchantRepository extends JpaRepository<Merchant, UUID> {

    boolean existsByContactEmail(String contactEmail);
}