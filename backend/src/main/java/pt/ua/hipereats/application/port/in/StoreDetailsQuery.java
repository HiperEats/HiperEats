package pt.ua.hipereats.application.port.in;

import java.util.Optional;
import pt.ua.hipereats.domain.fleet.RegisteredStore;

/** Inbound port: a store as it was registered, with its address, location and capacity (HE-859). */
public interface StoreDetailsQuery {

    /** The store with this id; empty when there is none. */
    Optional<RegisteredStore> findStore(long id);
}
