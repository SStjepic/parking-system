package rs.ac.uns.sep.team15.psp.transactions.mapper;

import java.math.RoundingMode;
import java.util.Currency;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import rs.ac.uns.sep.team15.psp.transactions.dto.InitTransactionResponse;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;

@Component
public class TransactionMapper {

    @Value("${psp.frontend-base-url}")
    private String frontendBaseUrl;

    public InitTransactionResponse toInitResponse(PspTransaction tx) {
        return new InitTransactionResponse(
                tx.getId().toString(),
                tx.getMerchantOrderId(),
                tx.getStatus(),
                formatAmount(tx),
                tx.getCurrency(),
                paymentUrl(tx),
                tx.getExpiresAt());
    }

    /** The database keeps 4 decimals; the API shows exactly the currency's own digits ("300.00", "300"). */
    public String formatAmount(PspTransaction tx) {
        int digits = Currency.getInstance(tx.getCurrency()).getDefaultFractionDigits();
        return tx.getAmount().setScale(digits, RoundingMode.UNNECESSARY).toPlainString();
    }

    /** The same URL for every repeated request while the transaction is open; null once final. */
    public String paymentUrl(PspTransaction tx) {
        if (tx.getStatus().isFinal()) {
            return null;
        }
        return UriComponentsBuilder.fromUriString(frontendBaseUrl)
                .pathSegment("pay", tx.getPaymentToken())
                .build()
                .toUriString();
    }
}