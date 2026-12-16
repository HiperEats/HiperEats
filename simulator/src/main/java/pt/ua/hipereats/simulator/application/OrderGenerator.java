package pt.ua.hipereats.simulator.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pt.ua.hipereats.simulator.domain.GeoPoint;
import pt.ua.hipereats.simulator.domain.Store;

/**
 * The simulated order generator (HE-215, Product Specification 4.4): while the stores are open, each store
 * gets one delivery order every {@code peakInterval} at peak (BR9 peak hours) and every
 * {@code offPeakInterval} off-peak, the first one as soon as it opens. The address is drawn with the
 * distribution of {@link TripPlanner#deliveryDistanceKm()} (by default 60 % within 2 km, 35 % between 2
 * and 3 km, 5 % beyond the delivery radius), in a random direction from the store.
 *
 * <p>Runs on the simulation clock: {@link #tick()} is called every telemetry interval.
 */
public class OrderGenerator {

    private static final Logger log = LoggerFactory.getLogger(OrderGenerator.class);

    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSXXX", Locale.ROOT);

    /** Synthetic street names: the addresses are not real (AGENTS.md, section 9). */
    static final List<String> STREETS = List.of(
            "Rua das Flores",
            "Rua do Comércio",
            "Avenida Central",
            "Rua da Estação",
            "Travessa do Mercado",
            "Rua dos Pescadores",
            "Largo da Igreja",
            "Rua Nova",
            "Avenida da Liberdade",
            "Rua do Sol");

    private static final int MAX_DOOR_NUMBER = 200;

    private final List<Store> stores;
    private final TripPlanner distances;
    private final RandomGenerator random;
    private final OrderPublisher publisher;
    private final Clock clock;
    private final TimeWindow openingHours;
    private final List<TimeWindow> peaks;
    private final Duration peakInterval;
    private final Duration offPeakInterval;
    private final Supplier<String> orderIds;
    /** When each store gets its next order; absent until its first one. */
    private final Map<String, Instant> nextOrderAt = new HashMap<>();

    @SuppressWarnings("java:S107") // one parameter per simulation value
    public OrderGenerator(
            List<Store> stores,
            TripPlanner distances,
            RandomGenerator random,
            OrderPublisher publisher,
            Clock clock,
            TimeWindow openingHours,
            List<TimeWindow> peaks,
            Duration peakInterval,
            Duration offPeakInterval,
            Supplier<String> orderIds) {
        this.stores = List.copyOf(stores);
        this.distances = distances;
        this.random = random;
        this.publisher = publisher;
        this.clock = clock;
        this.openingHours = openingHours;
        this.peaks = List.copyOf(peaks);
        this.peakInterval = peakInterval;
        this.offPeakInterval = offPeakInterval;
        this.orderIds = orderIds;
    }

    /** One step: every open store whose next order is due gets it. */
    public synchronized void tick() {
        Instant now = clock.instant();
        var time = OffsetDateTime.now(clock).toLocalTime();
        if (!openingHours.contains(time)) {
            return;
        }
        Duration interval = peaks.stream().anyMatch(peak -> peak.contains(time)) ? peakInterval : offPeakInterval;
        for (Store store : stores) {
            Instant due = nextOrderAt.get(store.code());
            if (due == null || !now.isBefore(due)) {
                publisher.publishOrder(orderFor(store));
                nextOrderAt.put(store.code(), now.plus(interval));
            }
        }
    }

    private DeliveryOrderMessage orderFor(Store store) {
        double km = distances.deliveryDistanceKm();
        GeoPoint address = store.location().destination(random.nextDouble(360), km);
        String street = STREETS.get(random.nextInt(STREETS.size()));
        int door = 1 + random.nextInt(MAX_DOOR_NUMBER);
        DeliveryOrderMessage order = new DeliveryOrderMessage(
                orderIds.get(),
                store.code(),
                street + " " + door + ", " + store.name(),
                address.latitude(),
                address.longitude(),
                OffsetDateTime.now(clock).format(TIMESTAMP));
        log.info(
                "Order {} for {}: {} ({} km)",
                order.orderId(),
                store.code(),
                order.deliveryAddress(),
                String.format(Locale.ROOT, "%.2f", km));
        return order;
    }
}
