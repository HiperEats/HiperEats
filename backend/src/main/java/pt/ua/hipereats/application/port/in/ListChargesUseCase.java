package pt.ua.hipereats.application.port.in;

import java.util.List;
import pt.ua.hipereats.domain.charge.Charge;

/** The chain manager and the admin see the charges to the chain (HE-204). */
public interface ListChargesUseCase {

    /** Every charge to the chain, the most recent first. */
    List<Charge> listCharges();
}
