package pt.ua.hipereats.adapters.out.persistence;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.DeliveryOrderRepository;
import pt.ua.hipereats.application.port.out.StoreLocation;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.order.DeliveryOrder;

/**
 * The delivery orders of the order generator, in PostgreSQL (HE-215). An order is taken while its latest
 * booking is reserved, in use or ended; one whose booking expired or was cancelled is open again.
 */
@Component
class JdbcDeliveryOrderRepository implements DeliveryOrderRepository {

    private static final String COLUMNS = "o.id, o.store_id, o.delivery_address, o.distance_km, o.created_at";
    private static final String HELD_BY_A_BOOKING = "EXISTS (SELECT 1 FROM bookings b WHERE b.id = o.booking_id"
            + " AND b.status IN ('RESERVED', 'IN_USE', 'ENDED'))";

    private final JdbcClient jdbc;

    JdbcDeliveryOrderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<StoreLocation> findLocatedStoreByCode(String storeCode) {
        return jdbc.sql("SELECT st.id, st.name, st.latitude, st.longitude FROM stores st"
                        + " JOIN scooters sc ON sc.store_id = st.id"
                        + " WHERE sc.code = :code AND st.latitude IS NOT NULL AND st.longitude IS NOT NULL")
                .param("code", storeCode + "-01")
                .query((row, number) -> new StoreLocation(
                        row.getLong("id"),
                        row.getString("name"),
                        new GeoPosition(row.getDouble("latitude"), row.getDouble("longitude"))))
                .optional();
    }

    @Override
    public boolean saveIfNew(
            String externalId,
            long storeId,
            String deliveryAddress,
            GeoPosition position,
            BigDecimal distanceKm,
            Instant createdAt) {
        return jdbc.sql("INSERT INTO delivery_orders"
                                + " (external_id, store_id, delivery_address, latitude, longitude, distance_km, created_at)"
                                + " VALUES (:externalId, :storeId, :address, :latitude, :longitude, :km, :createdAt)"
                                + " ON CONFLICT (external_id) DO NOTHING")
                        .param("externalId", externalId)
                        .param("storeId", storeId)
                        .param("address", deliveryAddress)
                        .param("latitude", position.latitude())
                        .param("longitude", position.longitude())
                        .param("km", distanceKm)
                        .param("createdAt", createdAt.atOffset(ZoneOffset.UTC))
                        .update()
                > 0;
    }

    @Override
    public Optional<DeliveryOrder> findById(long orderId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM delivery_orders o WHERE o.id = :id")
                .param("id", orderId)
                .query(JdbcDeliveryOrderRepository::toOrder)
                .optional();
    }

    @Override
    public Optional<DeliveryOrder> findAndLock(long orderId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM delivery_orders o WHERE o.id = :id FOR UPDATE")
                .param("id", orderId)
                .query(JdbcDeliveryOrderRepository::toOrder)
                .optional();
    }

    @Override
    public boolean isTaken(long orderId) {
        return jdbc.sql("SELECT " + HELD_BY_A_BOOKING + " FROM delivery_orders o WHERE o.id = :id")
                .param("id", orderId)
                .query(Boolean.class)
                .optional()
                .orElse(false);
    }

    @Override
    public void assign(long orderId, long bookingId) {
        jdbc.sql("UPDATE delivery_orders SET booking_id = :booking WHERE id = :id")
                .param("booking", bookingId)
                .param("id", orderId)
                .update();
    }

    @Override
    public List<DeliveryOrder> findOpen(long storeId, Instant since) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM delivery_orders o"
                        + " WHERE o.store_id = :storeId AND o.created_at >= :since AND NOT " + HELD_BY_A_BOOKING
                        + " ORDER BY o.created_at DESC, o.id DESC")
                .param("storeId", storeId)
                .param("since", since.atOffset(ZoneOffset.UTC))
                .query(JdbcDeliveryOrderRepository::toOrder)
                .list();
    }

    private static DeliveryOrder toOrder(ResultSet row, int number) throws SQLException {
        return new DeliveryOrder(
                row.getLong("id"),
                row.getLong("store_id"),
                row.getString("delivery_address"),
                row.getBigDecimal("distance_km"),
                row.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}
