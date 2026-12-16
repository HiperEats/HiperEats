package pt.ua.hipereats.application.port.out;

import java.util.List;
import pt.ua.hipereats.domain.fleet.RegisteredStore;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/**
 * Outbound port: what the public GBFS feed shows (HE-873), read in one query, because the feed is open
 * without a token and must not cost one query per store.
 */
public interface PublicFeedRepository {

    /** The stores that have a position, ordered by name, each with how many of its scooters are in each type and state. */
    List<LocatedStore> locatedStoresWithTheirScooters();

    /**
     * A store that has a position, with the number of its scooters.
     *
     * @param scooters one entry for each type and state that the store has at least one scooter of; empty when it has none
     */
    record LocatedStore(RegisteredStore store, List<ScooterCount> scooters) {}

    /** The number of scooters of a store in one type and state. */
    record ScooterCount(ScooterType type, ScooterState state, int count) {}
}
