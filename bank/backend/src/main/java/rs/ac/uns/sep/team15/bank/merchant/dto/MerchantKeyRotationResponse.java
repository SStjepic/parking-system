package rs.ac.uns.sep.team15.bank.merchant.dto;

public record MerchantKeyRotationResponse(String merchantId, String hmacKey) {

    @Override
    public String toString() {
        return "MerchantKeyRotationResponse[merchantId=" + merchantId + ", hmacKey=[REDACTED]]";
    }
}