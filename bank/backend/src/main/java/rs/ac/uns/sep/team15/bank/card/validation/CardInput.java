package rs.ac.uns.sep.team15.bank.card.validation;

public record CardInput(String pan, String expiry, String securityCode, String cardHolderName) {

    @Override
    public String toString() {
        return "CardInput[redacted]";
    }
}