package rs.ac.uns.sep.team15.bank.issuing.service;

import java.time.YearMonth;
import java.util.UUID;

import rs.ac.uns.sep.team15.bank.card.model.CardBrand;

public record IssuedCard(
        UUID cardId,
        String pan,
        YearMonth expiry,
        String cvv,
        String cardHolderName,
        CardBrand brand) {

    public String expiryText() {
        return String.format("%02d/%02d", expiry.getMonthValue(), expiry.getYear() % 100);
    }

    @Override
    public String toString() {
        return "IssuedCard[redacted]";
    }
}