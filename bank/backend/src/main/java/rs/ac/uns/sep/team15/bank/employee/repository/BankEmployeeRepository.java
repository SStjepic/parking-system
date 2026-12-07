package rs.ac.uns.sep.team15.bank.employee.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;

public interface BankEmployeeRepository extends JpaRepository<BankEmployee, UUID> {

    Optional<BankEmployee> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByRole(EmployeeRole role);
}