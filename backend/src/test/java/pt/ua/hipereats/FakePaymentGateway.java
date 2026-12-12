package pt.ua.hipereats;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import pt.ua.hipereats.application.port.out.PaymentGateway;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.PaymentFailedException;

/**
 * A fake Stripe for the tests (HE-204): it records the charges it is asked for, and refuses them or
 * does not answer on demand. The tests never call the real Stripe.
 */
public class FakePaymentGateway implements PaymentGateway {

    private final List<Charge> requests = new CopyOnWriteArrayList<>();
    private volatile boolean refusing;
    private volatile boolean silent;

    /** Every charge the application asked for, in order, whether it was accepted or not. */
    public List<Charge> requests() {
        return List.copyOf(requests);
    }

    public void refuseCharges() {
        refusing = true;
    }

    public void doNotAnswer() {
        silent = true;
    }

    /** Back to accepting charges, with no requests recorded. */
    public void reset() {
        requests.clear();
        refusing = false;
        silent = false;
    }

    @Override
    public String charge(Charge charge) {
        requests.add(charge);
        if (refusing) {
            throw new PaymentFailedException("Stripe refused the charge");
        }
        if (silent) {
            throw new PaymentFailedException("Stripe did not answer");
        }
        return "test-" + requests.size();
    }
}
