package pt.ua.hipereats.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import pt.ua.hipereats.application.port.out.DeliveryOrderRepository;
import pt.ua.hipereats.application.port.out.StoreLocation;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.order.DeliveryOrder;

/**
 * The delivery orders in memory, for the tests of the services (HE-215). An order assigned to a booking
 * is taken; the reopening of an order whose booking expired is the database's (JdbcDeliveryOrderRepositoryIT).
 */
final class InMemoryDeliveryOrders implements DeliveryOrderRepository {

    static final Instant CREATED_AT = Instant.parse("2026-12-07T19:30:00Z");

    private final Map<Long, DeliveryOrder> orders = new HashMap<>();
    private final Map<Long, Long> bookingOf = new HashMap<>();
    private final Map<String, StoreLocation> storesByCode = new HashMap<>();
    private final Map<String, DeliveryOrder> byExternalId = new HashMap<>();
    private long nextId = 1;

    /** A new open order of the store at this distance; its id. */
    long add(long storeId, String address, String distanceKm) {
        return add(storeId, address, distanceKm, CREATED_AT);
    }

    long add(long storeId, String address, String distanceKm, Instant createdAt) {
        long id = nextId++;
        orders.put(id, new DeliveryOrder(id, storeId, address, new BigDecimal(distanceKm), createdAt));
        return id;
    }

    void locateStore(String storeCode, StoreLocation store) {
        storesByCode.put(storeCode, store);
    }

    Optional<Long> bookingOf(long orderId) {
        return Optional.ofNullable(bookingOf.get(orderId));
    }

    Optional<DeliveryOrder> byExternalId(String externalId) {
        return Optional.ofNullable(byExternalId.get(externalId));
    }

    @Override
    public Optional<StoreLocation> findLocatedStoreByCode(String storeCode) {
        return Optional.ofNullable(storesByCode.get(storeCode));
    }

    @Override
    public boolean saveIfNew(
            String externalId,
            long storeId,
            String deliveryAddress,
            GeoPosition position,
            BigDecimal distanceKm,
            Instant createdAt) {
        if (byExternalId.containsKey(externalId)) {
            return false;
        }
        long id = nextId++;
        DeliveryOrder order = new DeliveryOrder(id, storeId, deliveryAddress, distanceKm, createdAt);
        orders.put(id, order);
        byExternalId.put(externalId, order);
        return true;
    }

    @Override
    public Optional<DeliveryOrder> findById(long orderId) {
        return Optional.ofNullable(orders.get(orderId));
    }

    @Override
    public Optional<DeliveryOrder> findAndLock(long orderId) {
        return findById(orderId);
    }

    @Override
    public boolean isTaken(long orderId) {
        return bookingOf.containsKey(orderId);
    }

    @Override
    public void assign(long orderId, long bookingId) {
        bookingOf.put(orderId, bookingId);
    }

    @Override
    public List<DeliveryOrder> findOpen(long storeId, Instant since) {
        List<DeliveryOrder> open = new ArrayList<>();
        orders.values().stream()
                .filter(order -> order.storeId() == storeId)
                .filter(order -> !order.createdAt().isBefore(since))
                .filter(order -> !isTaken(order.id()))
                .sorted((a, b) -> b.createdAt().compareTo(a.createdAt()))
                .forEach(open::add);
        return open;
    }
}
