package pt.ua.hipereats.domain.fleet;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * BR12: a use ends only when the scooter is locked within the parking area of a store, a circle around
 * the store's position. The radius comes from configuration (Product Specification, 3.2: 50 m).
 *
 * @param radiusMeters the radius of the parking area
 */
public record ParkingAreaRule(int radiusMeters) {

    /**
     * True if a scooter at {@code scooter} is within the parking area of the store at {@code store}, its
     * edge included. The distance is rounded to the centimetre, far finer than a position reported by a
     * scooter, so that the rounding errors of the computation do not move a scooter across the edge.
     */
    public boolean contains(GeoPosition store, GeoPosition scooter) {
        BigDecimal distance =
                BigDecimal.valueOf(store.distanceMetersTo(scooter)).setScale(2, RoundingMode.HALF_UP);
        return distance.compareTo(BigDecimal.valueOf(radiusMeters)) <= 0;
    }

    /**
     * The distance from the store to the scooter in whole metres, as a refusal tells it to the courier:
     * rounded up, so that a scooter just outside the area is never told to be at its edge (50.3 m is
     * told as 51 m). Rounded to the centimetre first, as in {@link #contains}.
     */
    public long metresBetween(GeoPosition store, GeoPosition scooter) {
        return BigDecimal.valueOf(store.distanceMetersTo(scooter))
                .setScale(2, RoundingMode.HALF_UP)
                .setScale(0, RoundingMode.CEILING)
                .longValueExact();
    }
}
