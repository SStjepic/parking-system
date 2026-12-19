package rs.ac.uns.sep.team15.psp.bank.dto;

/** Body of POST /api/bank/payments. Amount and timestamp are strings so the signed bytes are stable. */
public record BankInitRequest(
        String merchantId,
        String sellerTaxId,
        String amount,
        String currency,
        String stan,
        String pspTimestamp,
        String method,
        String returnUrl) {}