package rs.ac.uns.sep.team15.bank.customer.security;

import java.util.UUID;

public record ParsedCustomerToken(UUID customerId, CustomerTokenPhase phase, long passwordMarker) {
}