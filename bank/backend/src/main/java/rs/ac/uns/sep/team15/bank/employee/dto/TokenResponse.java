package rs.ac.uns.sep.team15.bank.employee.dto;

import rs.ac.uns.sep.team15.bank.employee.security.IssuedToken;

public record TokenResponse(String token, String phase, String expiresAt) {

    public static TokenResponse of(IssuedToken issued) {
        return new TokenResponse(issued.token(), issued.phase().name(), issued.expiresAt().toString());
    }

    @Override
    public String toString() {
        return "TokenResponse[redacted]";
    }
}