package pt.ua.hipereats.adapters.in.web;

import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.hipereats.domain.fleet.DeliveryRadiusRule;
import pt.ua.hipereats.domain.order.DeliveryOrder;

/**
 * A delivery order a courier can take (HE-215).
 *
 * @param id                 sent as {@code orderId} to list the scooters, reserve or start a use
 * @param deliveryDistanceKm    km from the store to the address, computed by the platform
 * @param deliveryRadiusKm      the delivery radius of the stores (BR2), from configuration
 * @param withinDeliveryRadius  false when the address is beyond the radius, so that a booking for it is refused (BR2, HE-1464)
 */
public record DeliveryOrderResponse(
        long id,
        String deliveryAddress,
        BigDecimal deliveryDistanceKm,
        BigDecimal deliveryRadiusKm,
        boolean withinDeliveryRadius,
        Instant createdAt) {

    static DeliveryOrderResponse from(DeliveryOrder order, DeliveryRadiusRule radiusRule) {
        return new DeliveryOrderResponse(
                order.id(),
                order.deliveryAddress(),
                order.distanceKm(),
                radiusRule.radiusKm(),
                radiusRule.covers(order.distanceKm()),
                order.createdAt());
    }
}
