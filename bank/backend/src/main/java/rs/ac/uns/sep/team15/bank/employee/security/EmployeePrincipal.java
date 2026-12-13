package rs.ac.uns.sep.team15.bank.employee.security;

import java.util.UUID;

import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;

public record EmployeePrincipal(UUID id, String email, EmployeeRole role, TokenPhase phase) {
}