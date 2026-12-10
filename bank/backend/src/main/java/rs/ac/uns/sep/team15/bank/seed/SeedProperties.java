package rs.ac.uns.sep.team15.bank.seed;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.seed")
public record SeedProperties(MerchantSeed psp, LegalEntitySeed parking, LegalEntitySeed webshop, String ipsTemporaryPassword) {

    @Override
    public String toString() { return "SeedProperties[redacted]"; }

    public record MerchantSeed(String name, String taxId, String merchantId, String hmacKey, String callbackUrl) {
    }

    public record LegalEntitySeed(String name, String taxId) {
    }
}