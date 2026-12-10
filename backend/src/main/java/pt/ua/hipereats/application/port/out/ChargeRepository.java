package pt.ua.hipereats.application.port.out;

import java.util.List;
import pt.ua.hipereats.domain.charge.Charge;

/** The charges to the chain (HE-204). */
public interface ChargeRepository {

    /** Stores the charge, new or changed; returns it with its id. */
    Charge save(Charge charge);

    /** Every charge, the most recent first. */
    List<Charge> findAllNewestFirst();
}
