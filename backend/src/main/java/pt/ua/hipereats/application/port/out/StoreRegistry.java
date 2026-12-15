package pt.ua.hipereats.application.port.out;

import java.util.Optional;
import pt.ua.hipereats.domain.fleet.NewStore;
import pt.ua.hipereats.domain.fleet.RegisteredStore;

/** Outbound port: the stores the operator registers, with their address and location (HE-859). */
public interface StoreRegistry {

    /**
     * Stores the store, unless another store has its name, whatever the case. Two registrations of
     * the same name at once store one store only.
     *
     * @throws pt.ua.hipereats.application.StoreNameAlreadyUsedException if another store has this name
     */
    RegisteredStore add(NewStore store);

    /** The store with this id; empty when there is none. */
    Optional<RegisteredStore> find(long id);
}
