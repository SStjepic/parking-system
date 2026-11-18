package rs.ac.uns.sep.team15.bank.customer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface BankCustomerRepository extends JpaRepository<BankCustomer, UUID> {
    Optional<BankCustomer> findByEmail(String email);
}
