package pt.ua.hipereats.domain.fleet;

/** A store as the operator registered it (HE-859), with its id. */
public record RegisteredStore(long id, String name, String address, GeoPosition position, int fleetCapacity) {}
