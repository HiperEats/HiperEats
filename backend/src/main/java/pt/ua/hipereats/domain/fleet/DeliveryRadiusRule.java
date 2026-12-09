package pt.ua.hipereats.domain.fleet;

import java.math.BigDecimal;

/**
 * BR2: a delivery address must be within the delivery radius of the store. The radius comes from
 * configuration (Product Specification, 3.2: 3 km). Until HE-215 the client sends the delivery
 * distance (team decision of 1 Dec).
 *
 * @param radiusKm the farthest delivery from the store
 */
public record DeliveryRadiusRule(BigDecimal radiusKm) {

    /** True if a delivery at this distance from the store is inside the radius (the radius included). */
    public boolean covers(BigDecimal deliveryDistanceKm) {
        return deliveryDistanceKm.compareTo(radiusKm) <= 0;
    }
}
