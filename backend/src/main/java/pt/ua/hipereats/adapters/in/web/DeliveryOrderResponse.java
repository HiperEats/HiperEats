package pt.ua.hipereats.adapters.in.web;

import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.hipereats.domain.order.DeliveryOrder;

/**
 * A delivery order a courier can take (HE-215).
 *
 * @param id                 sent as {@code orderId} to list the scooters, reserve or start a use
 * @param deliveryDistanceKm km from the store to the address, computed by the platform
 */
public record DeliveryOrderResponse(long id, String deliveryAddress, BigDecimal deliveryDistanceKm, Instant createdAt) {

    static DeliveryOrderResponse from(DeliveryOrder order) {
        return new DeliveryOrderResponse(order.id(), order.deliveryAddress(), order.distanceKm(), order.createdAt());
    }
}
