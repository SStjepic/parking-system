package rs.ac.uns.sep.team15.bank.payment.dto;

import java.util.List;

public record PaymentFormView(
        String sellerName,
        String amount,
        String currency,
        String amountRsd,
        String exchangeRate,
        String expiresAt,
        List<String> acceptedBrands,
        String method) {
}
