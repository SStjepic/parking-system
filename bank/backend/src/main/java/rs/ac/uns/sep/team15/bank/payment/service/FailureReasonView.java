package rs.ac.uns.sep.team15.bank.payment.service;

import rs.ac.uns.sep.team15.bank.payment.model.FailureReason;

public final class FailureReasonView {

    private FailureReasonView() {
    }

    public static String coarse(FailureReason reason) {
        if (reason == null) {
            return null;
        }
        return switch (reason) {
            case INVALID_CARD, CARD_EXPIRED, INVALID_CVV, HOLDER_NAME_MISMATCH -> "INVALID_CARD_DATA";
            case INSUFFICIENT_FUNDS -> "INSUFFICIENT_FUNDS";
            case FORM_EXPIRED -> "FORM_EXPIRED";
            case FORM_ALREADY_USED -> "FORM_ALREADY_USED";
            case RATE_UNAVAILABLE -> "RATE_UNAVAILABLE";
            default -> "INTERNAL_ERROR";
        };
    }
}