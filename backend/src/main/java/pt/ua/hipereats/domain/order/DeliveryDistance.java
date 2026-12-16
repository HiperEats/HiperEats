package pt.ua.hipereats.domain.order;

import java.math.BigDecimal;
import java.math.RoundingMode;
import pt.ua.hipereats.domain.fleet.GeoPosition;

/**
 * The delivery distance of an order (HE-215): from the store to the delivery position, in a straight
 * line, in km to the hundredth (10 m), as BR1, BR2 and BR14 read it. Half a hundredth rounds up, so a
 * delivery is never read as shorter than it is.
 */
public final class DeliveryDistance {

    private static final int METERS_PER_KM = 1_000;
    private static final int DECIMALS = 2;

    private DeliveryDistance() {}

    public static BigDecimal kmBetween(GeoPosition store, GeoPosition delivery) {
        double meters = store.distanceMetersTo(delivery);
        return BigDecimal.valueOf(meters).divide(BigDecimal.valueOf(METERS_PER_KM), DECIMALS, RoundingMode.HALF_UP);
    }
}
