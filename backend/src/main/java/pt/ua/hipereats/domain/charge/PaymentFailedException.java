package pt.ua.hipereats.domain.charge;

/** The payment of a charge was refused, or the payment service did not answer (HE-204). */
public class PaymentFailedException extends RuntimeException {

    public PaymentFailedException(String message) {
        super(message);
    }
}
