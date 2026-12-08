package rs.ac.uns.sep.team15.bank.merchant.dto;

public record MerchantCredentialsResponse(String merchantId, String name, String hmacKey, String callbackUrl) {

    @Override
    public String toString() {
        return "MerchantCredentialsResponse[merchantId=" + merchantId + ", name=" + name
                + ", hmacKey=[REDACTED], callbackUrl=[REDACTED]]";
    }
}