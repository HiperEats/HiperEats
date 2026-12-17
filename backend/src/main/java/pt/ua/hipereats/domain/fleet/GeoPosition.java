package pt.ua.hipereats.domain.fleet;

/**
 * A position on Earth in decimal degrees (WGS 84), as the scooters report it (telemetry) and as a store
 * is placed (HE-34).
 */
public record GeoPosition(double latitude, double longitude) {

    public GeoPosition {
        // Written so that NaN fails too: it is neither below nor above a limit.
        if (!(latitude >= -90 && latitude <= 90)) {
            throw new IllegalArgumentException("latitude must be between -90 and 90: " + latitude);
        }
        if (!(longitude >= -180 && longitude <= 180)) {
            throw new IllegalArgumentException("longitude must be between -180 and 180: " + longitude);
        }
    }

    /** Mean radius of the Earth, in metres; on this sphere, a few metres apart, the error is negligible. */
    private static final double EARTH_RADIUS_METERS = 6_371_000;

    /** The great-circle distance to another position, in metres (haversine formula). */
    public double distanceMetersTo(GeoPosition other) {
        double fromLatitude = Math.toRadians(latitude);
        double toLatitude = Math.toRadians(other.latitude);
        double latitudeDelta = toLatitude - fromLatitude;
        double longitudeDelta = Math.toRadians(other.longitude - longitude);
        double haversine = Math.pow(Math.sin(latitudeDelta / 2), 2)
                + Math.cos(fromLatitude) * Math.cos(toLatitude) * Math.pow(Math.sin(longitudeDelta / 2), 2);
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(haversine)));
    }
}
