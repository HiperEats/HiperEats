package pt.ua.hipereats.application;

/**
 * The use of a reserved scooter keeps the delivery it was reserved for (HE-32, BR5): a request that
 * sends another one is refused rather than silently ignored.
 */
public class DeliveryNotAllowedException extends RuntimeException {

    public DeliveryNotAllowedException() {
        super("The scooter is reserved for a delivery: start its use without deliveryAddress and deliveryDistanceKm");
    }
}
