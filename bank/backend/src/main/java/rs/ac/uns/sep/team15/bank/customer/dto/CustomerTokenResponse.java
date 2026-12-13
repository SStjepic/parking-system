package rs.ac.uns.sep.team15.bank.customer.dto;

import rs.ac.uns.sep.team15.bank.customer.security.IssuedCustomerToken;

public record CustomerTokenResponse(String token, String phase, String expiresAt) {

    public static CustomerTokenResponse of(IssuedCustomerToken issued) {
        return new CustomerTokenResponse(issued.token(), issued.phase().name(), issued.expiresAt().toString());
    }

    @Override
    public String toString() {
        return "CustomerTokenResponse[redacted]";
    }
}