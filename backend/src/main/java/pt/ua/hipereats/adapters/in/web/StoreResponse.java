package pt.ua.hipereats.adapters.in.web;

import pt.ua.hipereats.domain.fleet.RegisteredStore;

/**
 * A store as the API shows it once registered (HE-859). The stores created before HE-859 may have no
 * address and no location (null).
 */
public record StoreResponse(
        long id, String name, String address, Double latitude, Double longitude, int fleetCapacity) {

    static StoreResponse from(RegisteredStore store) {
        return new StoreResponse(
                store.id(),
                store.name(),
                store.address(),
                store.position() == null ? null : store.position().latitude(),
                store.position() == null ? null : store.position().longitude(),
                store.fleetCapacity());
    }
}
