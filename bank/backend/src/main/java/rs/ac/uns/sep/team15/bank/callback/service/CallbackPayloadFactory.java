package rs.ac.uns.sep.team15.bank.callback.service;

import java.math.RoundingMode;
import java.util.Currency;

import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.service.FailureReasonView;

public final class CallbackPayloadFactory {

    private CallbackPayloadFactory() {
    }

    public static String build(String eventId, BankTransaction transaction) {
        if (transaction.getStatus() == BankTransactionStatus.CREATED) {
            throw new IllegalArgumentException("Only final statuses are reported to the PSP");
        }
        int digits = Currency.getInstance(transaction.getCurrency()).getDefaultFractionDigits();
        return "{"
                + field("eventId", eventId) + ","
                + field("merchantId", transaction.getMerchant().getPspMerchantId()) + ","
                + field("stan", transaction.getStan()) + ","
                + field("pspTimestamp", transaction.getPspTimestamp().toString()) + ","
                + field("status", transaction.getStatus().name()) + ","
                + field("globalTransactionId", transaction.getGlobalTransactionId()) + ","
                + field("acquirerTimestamp",
                transaction.getAcquirerTimestamp() == null ? null : transaction.getAcquirerTimestamp().toString()) + ","
                + field("amount", transaction.getAmount().setScale(digits, RoundingMode.HALF_UP).toPlainString()) + ","
                + field("currency", transaction.getCurrency()) + ","
                + field("amountRsd", transaction.getAmountRsd().setScale(2, RoundingMode.HALF_UP).toPlainString()) + ","
                + field("failureReason", FailureReasonView.coarse(transaction.getFailureReason()))
                + "}";
    }

    private static String field(String name, String value) {
        return "\"" + name + "\":" + quote(value);
    }

    static String quote(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder out = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}