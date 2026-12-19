package rs.ac.uns.sep.team15.psp.bank.dto;

public record BankCallbackHeaders(String merchantId, String timestamp, String signature, String eventId) {}