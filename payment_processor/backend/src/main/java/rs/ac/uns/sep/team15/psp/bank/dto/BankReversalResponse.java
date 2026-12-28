package rs.ac.uns.sep.team15.psp.bank.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record BankReversalResponse(String merchantId, String status, String globalTransactionId,
                                   String amount, String currency) {
}