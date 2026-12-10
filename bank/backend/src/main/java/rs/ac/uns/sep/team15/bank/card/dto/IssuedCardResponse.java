package rs.ac.uns.sep.team15.bank.card.dto;

import java.util.UUID;

import rs.ac.uns.sep.team15.bank.card.model.CardBrand;
import rs.ac.uns.sep.team15.bank.issuing.service.IssuedCard;

public record IssuedCardResponse(
        UUID cardId,
        String pan,
        String expiry,
        String cvv,
        String cardHolderName,
        CardBrand brand) {

    public static IssuedCardResponse from(IssuedCard card) {
        return new IssuedCardResponse(card.cardId(), card.pan(), card.expiryText(), card.cvv(),
                card.cardHolderName(), card.brand());
    }

    @Override
    public String toString() {
        return "IssuedCardResponse[redacted]";
    }
}