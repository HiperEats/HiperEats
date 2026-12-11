package pt.ua.hipereats.application.port.out;

import pt.ua.hipereats.domain.charge.Charge;

/** Payments of the chain's charges: Stripe in test mode, or a fake in the tests (HE-204). */
public interface PaymentGateway {

    /**
     * Charges the amount of {@code charge} to the chain.
     *
     * @return the reference of the payment, kept on the charge
     * @throws pt.ua.hipereats.domain.charge.PaymentFailedException if the payment is refused or not answered
     */
    String charge(Charge charge);
}
