package pt.ua.hipereats.domain.fleet;

/**
 * A store as the operator registered it (HE-859), with its id. A store created before HE-859 may have no
 * address and no position (null).
 */
public record RegisteredStore(long id, String name, String address, GeoPosition position, int fleetCapacity) {}
