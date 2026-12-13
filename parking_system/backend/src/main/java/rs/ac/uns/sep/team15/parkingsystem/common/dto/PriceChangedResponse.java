package rs.ac.uns.sep.team15.parkingsystem.common.dto;

import java.util.Map;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;

/** {@link ErrorResponse} plus the current price. Clients detect a price change by the {@code price} field. */
public record PriceChangedResponse(int code, String message, Map<String, String> errors, Money price) {
}
