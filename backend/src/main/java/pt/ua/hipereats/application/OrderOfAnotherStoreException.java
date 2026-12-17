package pt.ua.hipereats.application;

/** The delivery order is for another store than the courier's (HE-215): 422. */
public class OrderOfAnotherStoreException extends RuntimeException {

    public OrderOfAnotherStoreException(long orderId) {
        super("Delivery order " + orderId + " is for another store");
    }
}
