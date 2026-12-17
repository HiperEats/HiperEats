package pt.ua.hipereats.simulator.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.simulator.domain.GeoPoint;
import pt.ua.hipereats.simulator.domain.Store;

/** The simulated order generator (HE-215, Product Specification 4.4). */
class OrderGeneratorTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 18);
    private static final Store AVEIRO = new Store("AV", "Aveiro", new GeoPoint(40.6405, -8.6538), 7, 3);
    private static final Store ILHAVO = new Store("IL", "Ílhavo", new GeoPoint(40.6005, -8.6669), 7, 3);

    private final List<DeliveryOrderMessage> published = new ArrayList<>();
    private final MovableClock clock = new MovableClock();
    private final AtomicInteger ids = new AtomicInteger();

    private OrderGenerator generator(List<Store> stores) {
        Random random = new Random(42);
        return new OrderGenerator(
                stores,
                new TripPlanner(random, 0.60, 0.35, 0.0, 2.0, 3.0, 1.2),
                random,
                published::add,
                clock,
                TimeWindow.parse("10:00-23:00"),
                List.of(TimeWindow.parse("11:30-14:30"), TimeWindow.parse("19:00-22:00")),
                Duration.ofMinutes(3),
                Duration.ofMinutes(15),
                () -> "ord-" + ids.incrementAndGet());
    }

    private void at(String time) {
        clock.now = DAY.atTime(LocalTime.parse(time)).atZone(LISBON).toInstant();
    }

    @Test
    void whenTheStoresOpen_thenEachStoreGetsAnOrderAtOnce() {
        OrderGenerator generator = generator(List.of(AVEIRO, ILHAVO));
        at("10:00");

        generator.tick();

        assertThat(published).extracting(DeliveryOrderMessage::storeCode).containsExactly("AV", "IL");
        DeliveryOrderMessage order = published.getFirst();
        assertThat(order.orderId()).isEqualTo("ord-1");
        assertThat(order.deliveryAddress()).endsWith(", Aveiro");
        assertThat(order.createdAt()).isEqualTo("2026-12-18T10:00:00.000Z");
    }

    @Test
    void whenOffPeak_thenAStoreGetsAnOrderEvery15Minutes() {
        OrderGenerator generator = generator(List.of(AVEIRO));
        at("10:00");
        generator.tick();

        at("10:14:59");
        generator.tick();
        assertThat(published).hasSize(1);

        at("10:15");
        generator.tick();
        assertThat(published).hasSize(2);
    }

    @Test
    void whenAtPeak_thenAStoreGetsAnOrderEvery3Minutes() {
        OrderGenerator generator = generator(List.of(AVEIRO));
        at("19:00");
        generator.tick();

        at("19:02:59");
        generator.tick();
        assertThat(published).hasSize(1);

        at("19:03");
        generator.tick();
        assertThat(published).hasSize(2);
    }

    @Test
    void whenTheStoresAreClosed_thenThereAreNoOrders() {
        OrderGenerator generator = generator(List.of(AVEIRO));

        for (String time : List.of("09:59:59", "23:00", "03:00")) {
            at(time);
            generator.tick();
        }

        assertThat(published).isEmpty();
    }

    @Test
    void whenManyOrdersAreGenerated_thenTheirDistancesFollowTheSpecification() {
        List<Store> stores = IntStream.range(0, 100)
                .mapToObj(i -> new Store("S" + i, "Store " + i, AVEIRO.location(), 7, 3))
                .toList();
        OrderGenerator generator = generator(stores);
        for (int minute = 0; minute < 13 * 60; minute += 15) {
            at(LocalTime.of(10, 0).plusMinutes(minute).toString());
            generator.tick();
        }

        List<Double> km = published.stream()
                .map(order -> AVEIRO.location().distanceKm(new GeoPoint(order.latitude(), order.longitude())))
                .toList();
        assertThat(km).hasSizeGreaterThan(4_000);
        // 60 % within 2 km, 35 % between 2 and 3 km, 5 % beyond the delivery radius.
        assertThat(share(km, 0, 2)).isCloseTo(0.60, within(0.03));
        assertThat(share(km, 2, 3)).isCloseTo(0.35, within(0.03));
        assertThat(share(km, 3, 4)).isCloseTo(0.05, within(0.02));
    }

    private static double share(List<Double> km, double from, double to) {
        return km.stream().filter(d -> d > from && d <= to).count() / (double) km.size();
    }

    /** A clock the test moves. */
    private static final class MovableClock extends Clock {
        private Instant now = Instant.EPOCH;

        @Override
        public ZoneId getZone() {
            return LISBON;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
