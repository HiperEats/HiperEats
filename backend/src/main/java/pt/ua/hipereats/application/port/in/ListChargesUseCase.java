package pt.ua.hipereats.application.port.in;

import java.util.List;

/** The chain manager and the admin see the charges to the chain (HE-204, HE-206). */
public interface ListChargesUseCase {

    /** Every charge to the chain, the most recent first, with the scooter and the store of its use. */
    List<ChargeListing> listCharges();
}
