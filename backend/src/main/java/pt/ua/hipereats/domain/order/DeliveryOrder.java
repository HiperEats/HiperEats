package pt.ua.hipereats.domain.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * A delivery order of the simulated order generator, for one store (HE-215, Product Specification 3.1).
 * A booking serves one order: the delivery distance checked by BR1, BR2 and BR14 is the order's, which
 * the platform computed from the store's location.
 *
 * @param id              the platform's id, sent by the courier as {@code orderId}
 * @param storeId         the store the order is for
 * @param deliveryAddress the address as the generator gives it
 * @param distanceKm      km from the store to the address, in a straight line, to the hundredth
 * @param createdAt       when the generator created it
 */
public record DeliveryOrder(long id, long storeId, String deliveryAddress, BigDecimal distanceKm, Instant createdAt) {

    public DeliveryOrder {
        Objects.requireNonNull(deliveryAddress, "deliveryAddress");
        Objects.requireNonNull(distanceKm, "distanceKm");
        Objects.requireNonNull(createdAt, "createdAt");
    }
}
