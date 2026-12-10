package pt.ua.hipereats.application.port.out;

import pt.ua.hipereats.domain.fleet.GeoPosition;

/** Where a store is (HE-34: its parking area, BR12). */
public record StoreLocation(long storeId, String name, GeoPosition position) {}
