package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.fleet.NewStore;
import pt.ua.hipereats.domain.fleet.RegisteredStore;

/** Inbound port: the operator registers a store of the chain (HE-859). */
public interface RegisterStoreUseCase {

    /**
     * Stores the new store, which can then receive scooters up to its capacity (BR13).
     *
     * @throws pt.ua.hipereats.application.StoreNameAlreadyUsedException if another store has this name
     */
    RegisteredStore register(NewStore store);
}
