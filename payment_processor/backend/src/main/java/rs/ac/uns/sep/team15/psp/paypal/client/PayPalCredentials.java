package rs.ac.uns.sep.team15.psp.paypal.client;

public final class PayPalCredentials {

    private final String clientId;
    private final String clientSecret;

    public PayPalCredentials(String clientId, String clientSecret) {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    public String clientId() {
        return clientId;
    }

    public String clientSecret() {
        return clientSecret;
    }
}
