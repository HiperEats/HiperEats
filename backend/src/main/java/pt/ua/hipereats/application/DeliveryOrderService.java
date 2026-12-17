package pt.ua.hipereats.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.NewDeliveryOrder;
import pt.ua.hipereats.application.port.in.OpenOrdersQuery;
import pt.ua.hipereats.application.port.in.RecordDeliveryOrderUseCase;
import pt.ua.hipereats.application.port.out.DeliveryOrderRepository;
import pt.ua.hipereats.application.port.out.StoreLocation;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.order.DeliveryDistance;
import pt.ua.hipereats.domain.order.DeliveryOrder;

/**
 * The delivery orders of the simulated order generator (HE-215): each one is stored with the distance
 * the platform computes from its store's location, and the couriers of the store see the open ones.
 */
@Service
public class DeliveryOrderService implements RecordDeliveryOrderUseCase, OpenOrdersQuery {

    /** The bookings store the distance as NUMERIC(6, 2). */
    private static final BigDecimal MAX_DISTANCE_KM = new BigDecimal("9999.99");

    private static final Logger log = LoggerFactory.getLogger(DeliveryOrderService.class);

    private final DeliveryOrderRepository orders;
    private final UserAccountRepository accounts;
    private final Clock clock;
    private final Duration openFor;

    public DeliveryOrderService(
            DeliveryOrderRepository orders,
            UserAccountRepository accounts,
            Clock clock,
            @Value("${hipereats.orders.open-for}") Duration openFor) {
        this.orders = orders;
        this.accounts = accounts;
        this.clock = clock;
        this.openFor = openFor;
    }

    @Override
    @Transactional
    public Result record(NewDeliveryOrder order) {
        Optional<StoreLocation> store = orders.findLocatedStoreByCode(order.storeCode());
        if (store.isEmpty()) {
            log.warn("Order {} dropped: no store {} with a location", order.externalId(), order.storeCode());
            return Result.IGNORED_UNKNOWN_STORE;
        }
        BigDecimal distanceKm = DeliveryDistance.kmBetween(store.get().position(), order.position());
        if (distanceKm.compareTo(MAX_DISTANCE_KM) > 0) {
            log.warn("Order {} dropped: {} km from its store", order.externalId(), distanceKm);
            return Result.IGNORED_TOO_FAR;
        }
        if (distanceKm.signum() == 0) {
            log.warn("Order {} dropped: at its store, 0 km away", order.externalId());
            return Result.IGNORED_AT_THE_STORE;
        }
        boolean stored = orders.saveIfNew(
                order.externalId(),
                store.get().storeId(),
                order.deliveryAddress(),
                order.position(),
                distanceKm,
                order.createdAt());
        return stored ? Result.RECORDED : Result.IGNORED_DUPLICATE;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeliveryOrder> openOrdersFor(String courierEmail) {
        return accounts.findByEmail(UserAccount.normalizeEmail(courierEmail))
                .map(UserAccount::storeId)
                .map(storeId -> orders.findOpen(storeId, clock.instant().minus(openFor)))
                .orElse(List.of());
    }
}
