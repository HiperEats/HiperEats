package pt.ua.hipereats.simulator.application;

/**
 * A delivery order of the order generator, published on {@code hipereats/orders} (HE-215, Product
 * Specification 3.1 and 4.4). It has no distance: the platform computes it from the store's location.
 *
 * @param orderId         unique id of the order, so that the platform stores an order delivered twice once
 * @param storeCode       the store's code, the prefix of its scooter codes ("AV" for "AV-01")
 * @param deliveryAddress the address, as text
 * @param latitude        the position of the address (WGS 84)
 * @param longitude       the position of the address (WGS 84)
 * @param createdAt       ISO-8601 with offset and 3 decimals, as the telemetry timestamp
 */
public record DeliveryOrderMessage(
        String orderId,
        String storeCode,
        String deliveryAddress,
        double latitude,
        double longitude,
        String createdAt) {}
