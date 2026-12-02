package pt.ua.hipereats.application.port.out;

import java.util.List;
import java.util.Optional;
import pt.ua.hipereats.application.port.in.StoreSummary;
import pt.ua.hipereats.domain.fleet.Store;

/** Outbound port: the stores and the size of their fleets. */
public interface StoreRepository {

    /**
     * Loads the store with its current number of scooters and locks it until the transaction ends,
     * so that registrations at the same store run one after the other (BR13 under concurrency).
     */
    Optional<Store> findAndLock(long storeId);

    /** Whether a store with this id exists (HE-35: the store of a new account). */
    boolean exists(long storeId);

    /** Every store with its id and name, ordered by name (HE-267). */
    List<StoreSummary> listAll();
}
