package pt.ua.hipereats.application.port.in;

import java.time.Instant;
import java.util.Map;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.ScooterType;

/**
 * A store as a station of the public feed (HE-873). It has nothing about the couriers or the bookings.
 *
 * @param capacity  the fleet capacity of the store
 * @param available the scooters that can be reserved now, by type; every type is present, with 0 when none
 * @param disabled  the scooters at the store that cannot be reserved: in maintenance or not yet activated
 * @param lastReported when a scooter of the store last reported to the platform; null if none ever has
 */
public record PublicStation(
        long storeId,
        String name,
        GeoPosition position,
        int capacity,
        Map<ScooterType, Integer> available,
        int disabled,
        Instant lastReported) {

    /** The scooters that can be reserved now, of every type. */
    public int availableTotal() {
        return available.values().stream().mapToInt(Integer::intValue).sum();
    }
}
