package pt.ua.hipereats.application.port.in;

import java.time.Instant;
import java.util.Objects;
import pt.ua.hipereats.domain.fleet.GeoPosition;

/**
 * An order as the order generator publishes it (HE-215): its own id, the store's code (the prefix of the
 * store's scooter codes), the delivery address and position, and when it was created. It carries no
 * distance: the platform computes it.
 */
public record NewDeliveryOrder(
        String externalId, String storeCode, String deliveryAddress, GeoPosition position, Instant createdAt) {

    public NewDeliveryOrder {
        Objects.requireNonNull(externalId, "externalId");
        Objects.requireNonNull(storeCode, "storeCode");
        Objects.requireNonNull(deliveryAddress, "deliveryAddress");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(createdAt, "createdAt");
    }
}
