package pt.ua.hipereats.domain.fleet;

/** Positions at a given distance from another, for the tests of BR12 (HE-34). */
public final class Positions {

    /** Metres in one degree of latitude, on the sphere of the mean Earth radius (6 371 km). */
    private static final double METRES_PER_DEGREE = 6_371_000 * Math.PI / 180;

    private Positions() {}

    /** The position {@code metres} north of {@code from}, along its meridian. */
    public static GeoPosition north(GeoPosition from, double metres) {
        return new GeoPosition(from.latitude() + metres / METRES_PER_DEGREE, from.longitude());
    }
}
