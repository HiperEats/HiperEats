package pt.ua.hipereats.domain.fleet;

/**
 * BR12: a use ends only when the scooter is locked within the parking area of a store, a circle around
 * the store's position. The radius comes from configuration (Product Specification, 3.2: 50 m).
 *
 * @param radiusMeters the radius of the parking area
 */
public record ParkingAreaRule(int radiusMeters) {

    /** True if a scooter at {@code scooter} is within the parking area of the store at {@code store}. */
    public boolean contains(GeoPosition store, GeoPosition scooter) {
        throw new UnsupportedOperationException("HE-34");
    }
}
