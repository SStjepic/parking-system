package rs.ac.uns.sep.team15.psp.webhook.client;

public record DeliveryResult(boolean delivered, Integer httpStatus, String error) {

    static DeliveryResult ok(int httpStatus) {
        return new DeliveryResult(true, httpStatus, null);
    }

    static DeliveryResult failed(Integer httpStatus, String error) {
        return new DeliveryResult(false, httpStatus, error);
    }
}