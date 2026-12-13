package rs.ac.uns.sep.team15.bank.employee.dto;

import java.time.Instant;
import java.util.UUID;

public record EmployeeAdminView(
        UUID id,
        String email,
        String fullName,
        String role,
        String status,
        boolean mfaEnabled,
        boolean mustChangePassword,
        Instant createdAt,
        Instant lastLoginAt) {
}