package pt.ua.hipereats.application.port.out;

import java.util.List;
import pt.ua.hipereats.domain.charge.Charge;

/** The charges to the chain (HE-204, HE-206). */
public interface ChargeRepository {

    /** Stores the charge, new or changed; returns it with its id. */
    Charge save(Charge charge);

    /** Every charge, the most recent first, with the scooter and the store of its use (HE-206). */
    List<ChargeAtStore> findAllNewestFirst();

    /** Every charge still PENDING, the oldest first: their payment is not known (HE-204, start-up recovery). */
    List<Charge> findAllPending();
}
