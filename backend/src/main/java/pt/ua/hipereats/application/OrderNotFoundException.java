package pt.ua.hipereats.application;

/** No delivery order with this id (HE-215): 404. */
public class OrderNotFoundException extends RuntimeException {

    public OrderNotFoundException(long orderId) {
        super("No delivery order " + orderId);
    }
}
