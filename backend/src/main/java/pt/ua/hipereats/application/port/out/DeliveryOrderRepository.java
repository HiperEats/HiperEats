package pt.ua.hipereats.application.port.out;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.order.DeliveryOrder;

/** Outbound port: the delivery orders of the order generator (HE-215). */
public interface DeliveryOrderRepository {

    /**
     * The store of the generator's store code, with its position: the store of scooter
     * {@code <storeCode>-01}, as in the demo data (docs/demo-data.md). Empty when there is no such store
     * or it has no position, since then the distance of its orders cannot be computed.
     */
    Optional<StoreLocation> findLocatedStoreByCode(String storeCode);

    /**
     * Stores an order unless one with the same {@code externalId} was stored before (MQTT can deliver it
     * twice).
     *
     * @return true if it was stored now
     */
    boolean saveIfNew(
            String externalId,
            long storeId,
            String deliveryAddress,
            GeoPosition position,
            BigDecimal distanceKm,
            Instant createdAt);

    Optional<DeliveryOrder> findById(long orderId);

    /** The order, with its row locked until the end of the transaction, so two couriers cannot take it at once. */
    Optional<DeliveryOrder> findAndLock(long orderId);

    /** Whether a booking holds the order: reserved, in use or ended. An expired or cancelled one does not. */
    boolean isTaken(long orderId);

    /** The order is served by this booking from now on. */
    void assign(long orderId, long bookingId);

    /** The orders of the store created at {@code since} or later that no booking holds, the newest first. */
    List<DeliveryOrder> findOpen(long storeId, Instant since);
}
