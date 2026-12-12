package rs.ac.uns.sep.team15.psp.merchant;

public class MerchantAlreadyExistsException extends RuntimeException {

    public MerchantAlreadyExistsException(String email) {
        super("Merchant or user already exists: " + email);
    }
}