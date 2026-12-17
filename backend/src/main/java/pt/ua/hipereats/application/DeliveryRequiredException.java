package pt.ua.hipereats.application;

/** A use started without a reservation needs the delivery order it is for (HE-32, HE-215). */
public class DeliveryRequiredException extends RuntimeException {

    public DeliveryRequiredException() {
        super("orderId is required to start a use without a reservation");
    }
}
