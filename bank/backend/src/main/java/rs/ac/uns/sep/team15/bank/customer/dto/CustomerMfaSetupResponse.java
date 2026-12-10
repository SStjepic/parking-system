package rs.ac.uns.sep.team15.bank.customer.dto;

public record CustomerMfaSetupResponse(String secret, String otpauthUri) {

    @Override
    public String toString() {
        return "CustomerMfaSetupResponse[redacted]";
    }
}