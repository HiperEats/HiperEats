package pt.ua.hipereats.application.port.out;

import java.math.BigDecimal;

/** Outbound port: the kilometres each use has covered, from the scooter's telemetry (HE-198, BR10). */
public interface UseDistanceRepository {

    /** The kilometres the use has covered so far; zero while no distance is recorded. */
    BigDecimal distanceOf(long bookingId);

    /** Adds {@code kilometres} to the distance of the use in one step, so that concurrent readings add up. */
    void add(long bookingId, BigDecimal kilometres);
}
