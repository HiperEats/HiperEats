package pt.ua.hipereats.application;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.AvailableScooter;
import pt.ua.hipereats.application.port.in.AvailableScootersQuery;
import pt.ua.hipereats.application.port.out.DeliveryOrderRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.RangeRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterTypeRule;

/** Vehicle discovery: what a courier sees when choosing a scooter (HE-31). */
@Service
public class ScooterDiscoveryService implements AvailableScootersQuery {

    private final ScooterRepository scooters;
    private final TelemetryRepository telemetry;
    private final UserAccountRepository accounts;
    private final RangeRule rangeRule;
    private final ScooterTypeRule typeRule;
    private final BookingOrders orders;

    public ScooterDiscoveryService(
            ScooterRepository scooters,
            TelemetryRepository telemetry,
            UserAccountRepository accounts,
            DeliveryOrderRepository orders,
            RangeRule rangeRule,
            ScooterTypeRule typeRule) {
        this.scooters = scooters;
        this.telemetry = telemetry;
        this.accounts = accounts;
        this.rangeRule = rangeRule;
        this.typeRule = typeRule;
        this.orders = new BookingOrders(orders);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AvailableScooter> availableFor(String courierEmail, BigDecimal deliveryDistanceKm) {
        Optional<Long> courierStore = accounts.findByEmail(courierEmail).map(UserAccount::storeId);
        if (courierStore.isEmpty()) {
            return List.of();
        }
        return scooters.findByStoreAndState(courierStore.get(), ScooterState.AVAILABLE).stream()
                .filter(scooter -> typeRule.serves(scooter.type(), deliveryDistanceKm))
                .flatMap(scooter -> withBattery(scooter).stream())
                .filter(scooter -> rangeRule.covers(scooter.type(), scooter.batteryPercent(), deliveryDistanceKm))
                .sorted(Comparator.comparing(AvailableScooter::code))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AvailableScooter> availableForOrder(String courierEmail, long orderId) {
        UserAccount courier = accounts.findByEmail(UserAccount.normalizeEmail(courierEmail))
                .orElseThrow(() -> new OrderOfAnotherStoreException(orderId));
        return availableFor(courierEmail, orders.readFor(courier, orderId).distanceKm());
    }

    /** The scooter with its latest reported battery, or empty if it has not reported yet. */
    private Optional<AvailableScooter> withBattery(Scooter scooter) {
        return telemetry
                .findLatest(scooter.code())
                .map(reading -> new AvailableScooter(scooter.code(), scooter.type(), reading.batteryPercent()));
    }
}
