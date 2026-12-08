package rs.ac.uns.sep.team15.bank.customer.security;

import java.time.Instant;

public record IssuedCustomerToken(String token, Instant expiresAt, CustomerTokenPhase phase) {

    @Override
    public String toString() {
        return "IssuedCustomerToken[redacted]";
    }
}