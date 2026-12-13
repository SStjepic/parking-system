package rs.ac.uns.sep.team15.bank.ips.dto;

public record IpsPreview(String previewId, String recipientName, String recipientAccount, String amount,
                         String currency, String purpose, String reference, String payerAccount, String expiresAt) { }
