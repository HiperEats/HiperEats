package pt.ua.hipereats.application;

/** A use started without a reservation needs the delivery it is for: its address and distance (HE-32). */
public class DeliveryRequiredException extends RuntimeException {

    public DeliveryRequiredException() {
        super("deliveryAddress and deliveryDistanceKm are required to start a use without a reservation");
    }
}
