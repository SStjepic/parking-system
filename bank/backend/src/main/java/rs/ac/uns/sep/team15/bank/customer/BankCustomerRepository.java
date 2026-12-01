package rs.ac.uns.sep.team15.bank.customer;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BankCustomerRepository extends JpaRepository<BankCustomer, UUID> {

    Optional<BankCustomer> findByEmail(String email);

    Optional<BankCustomer> findByTaxId(String taxId);

    boolean existsByTaxId(String taxId);
}