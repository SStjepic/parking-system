package rs.ac.uns.sep.team15.bank.employee.dto;

public record MfaSetupResponse(String secret, String otpauthUri) {

    @Override
    public String toString() {
        return "MfaSetupResponse[redacted]";
    }
}