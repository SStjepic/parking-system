package rs.ac.uns.sep.team15.bank.employee.security;

import java.util.UUID;

public record ParsedToken(UUID employeeId, TokenPhase phase, long passwordMarker) {
}