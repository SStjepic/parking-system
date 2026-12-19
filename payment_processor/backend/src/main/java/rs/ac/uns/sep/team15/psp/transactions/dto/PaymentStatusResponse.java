package rs.ac.uns.sep.team15.psp.transactions.dto;

import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;

/** Polled by the return page. redirectUrl is set only when the status is final. */
public record PaymentStatusResponse(TransactionStatus status, boolean finished, String redirectUrl) {}