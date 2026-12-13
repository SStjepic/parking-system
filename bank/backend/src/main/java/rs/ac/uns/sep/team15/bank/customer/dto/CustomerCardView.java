package rs.ac.uns.sep.team15.bank.customer.dto;

import java.util.UUID;

import rs.ac.uns.sep.team15.bank.card.model.Card;

public record CustomerCardView(
        UUID id,
        String last4,
        short expiryMonth,
        short expiryYear,
        String cardholderName) {

    public static CustomerCardView from(Card card) {
        return new CustomerCardView(card.getId(), card.getLast4(), card.getExpiryMonth(), card.getExpiryYear(),
                card.getCardholderName());
    }
}