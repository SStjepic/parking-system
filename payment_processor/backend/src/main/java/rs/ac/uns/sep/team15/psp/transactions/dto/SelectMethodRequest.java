package rs.ac.uns.sep.team15.psp.transactions.dto;

import jakarta.validation.constraints.NotNull;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;

public record SelectMethodRequest(@NotNull PaymentMethodCode method) {}