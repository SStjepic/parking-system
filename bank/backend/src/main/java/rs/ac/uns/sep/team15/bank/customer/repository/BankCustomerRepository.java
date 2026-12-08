package rs.ac.uns.sep.team15.bank.customer.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;

public interface BankCustomerRepository extends JpaRepository<BankCustomer, UUID> {

    Optional<BankCustomer> findByEmail(String email);

    Optional<BankCustomer> findByJmbgHash(String jmbgHash);

    Optional<BankCustomer> findByTaxId(String taxId);

    boolean existsByTaxId(String taxId);
}