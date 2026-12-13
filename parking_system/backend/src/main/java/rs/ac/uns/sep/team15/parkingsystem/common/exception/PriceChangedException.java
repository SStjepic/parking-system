package rs.ac.uns.sep.team15.parkingsystem.common.exception;

import lombok.Getter;
import rs.ac.uns.sep.team15.parkingsystem.common.Money;

/** A 409 that tells the client the current price, so it can show it and let the user confirm again. */
@Getter
public class PriceChangedException extends ConflictException {

    private final transient Money price;

    public PriceChangedException(Money price) {
        super("The price has changed");
        this.price = price;
    }

}
