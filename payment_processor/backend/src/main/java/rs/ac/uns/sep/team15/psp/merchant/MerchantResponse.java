package rs.ac.uns.sep.team15.psp.merchant;

import java.time.Instant;
import java.util.UUID;

public record MerchantResponse(UUID id, String name, String contactEmail,
                               MerchantStatus status, Instant createdAt) {

    static MerchantResponse from(Merchant merchant) {
        return new MerchantResponse(merchant.getId(), merchant.getName(), merchant.getContactEmail(),
                merchant.getStatus(), merchant.getCreatedAt());
    }
}