package rs.ac.uns.sep.team15.bank.employee.security;

import java.time.Instant;

public record IssuedToken(String token, Instant expiresAt, TokenPhase phase) {

    @Override
    public String toString() {
        return "IssuedToken[redacted]";
    }
}