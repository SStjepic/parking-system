package rs.ac.uns.sep.team15.bank.payment.dto;


public record CardPaymentResult(String outcome, String reason, String redirectUrl) {

    public static final String SUCCESS = "SUCCESS";
    public static final String FAILED = "FAILED";
    public static final String CARD_DATA = "CARD_DATA";
    public static final String INSUFFICIENT_FUNDS = "INSUFFICIENT_FUNDS";
}