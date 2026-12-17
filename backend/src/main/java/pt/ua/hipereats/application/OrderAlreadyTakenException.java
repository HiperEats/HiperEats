package pt.ua.hipereats.application;

/** Another booking already holds the delivery order (HE-215): 409. */
public class OrderAlreadyTakenException extends RuntimeException {

    public OrderAlreadyTakenException(long orderId) {
        super("Delivery order " + orderId + " is already taken");
    }
}
