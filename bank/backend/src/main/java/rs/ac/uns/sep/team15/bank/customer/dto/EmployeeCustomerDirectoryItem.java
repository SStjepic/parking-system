package rs.ac.uns.sep.team15.bank.customer.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record EmployeeCustomerDirectoryItem(
        UUID id,
        String customerType,
        String fullName,
        String email,
        Instant createdAt,
        List<EmployeeCustomerAccountView> accounts) {
}