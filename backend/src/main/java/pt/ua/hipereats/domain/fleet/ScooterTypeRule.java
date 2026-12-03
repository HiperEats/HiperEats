package pt.ua.hipereats.domain.fleet;

import java.math.BigDecimal;

/**
 * BR14: a standard scooter serves deliveries only up to a shorter distance; farther deliveries need a
 * long-range scooter. The limit comes from configuration (Product Specification, 3.2: 2 km).
 * Kilometres are {@code BigDecimal}, so that 2.00 km and 2.01 km are compared exactly. The delivery
 * radius itself (BR2) is not checked here: it applies when a courier reserves a scooter or starts a
 * use (HE-32, HE-33).
 *
 * @param standardMaxDistanceKm the farthest delivery a standard scooter serves (2 km)
 */
public record ScooterTypeRule(BigDecimal standardMaxDistanceKm) {

    /** True if a scooter of this type serves a delivery at this distance. */
    public boolean serves(ScooterType type, BigDecimal deliveryDistanceKm) {
        return switch (type) {
            case STANDARD -> deliveryDistanceKm.compareTo(standardMaxDistanceKm) <= 0;
            case LONG_RANGE -> true;
        };
    }
}
