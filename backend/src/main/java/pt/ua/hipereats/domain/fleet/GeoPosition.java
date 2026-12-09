package pt.ua.hipereats.domain.fleet;

/**
 * A position on Earth in decimal degrees (WGS 84), as the scooters report it (telemetry) and as a store
 * is placed (HE-34).
 */
public record GeoPosition(double latitude, double longitude) {

    public GeoPosition {
        if (latitude < -90 || latitude > 90) {
            throw new IllegalArgumentException("latitude must be between -90 and 90: " + latitude);
        }
        if (longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("longitude must be between -180 and 180: " + longitude);
        }
    }

    /** The great-circle distance to another position, in metres. */
    public double distanceMetersTo(GeoPosition other) {
        throw new UnsupportedOperationException("HE-34");
    }
}
