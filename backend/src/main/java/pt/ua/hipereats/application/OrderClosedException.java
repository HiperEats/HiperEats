package pt.ua.hipereats.application;

/** The delivery order is older than the open window, so it can no longer be booked (HE-215): 409. */
public class OrderClosedException extends RuntimeException {

    public OrderClosedException(long orderId) {
        super("Delivery order " + orderId + " is no longer open");
    }
}
