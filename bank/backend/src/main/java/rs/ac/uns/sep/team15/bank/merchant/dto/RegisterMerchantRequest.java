package rs.ac.uns.sep.team15.bank.merchant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterMerchantRequest(
        @NotBlank @Size(max = 11) String pspTaxId,
        @NotBlank @Size(max = 512) String callbackUrl) {

    @Override
    public String toString() {
        return "RegisterMerchantRequest[pspTaxId=" + pspTaxId + ", callbackUrl=[REDACTED]]";
    }
}