package rs.ac.uns.sep.team15.psp.config;

import java.util.UUID;

/** The authenticated PSP client (merchant) behind an API key. */
public record MerchantPrincipal(UUID merchantId) {}