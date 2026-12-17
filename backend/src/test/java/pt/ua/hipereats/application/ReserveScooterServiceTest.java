package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.application.port.in.ReserveScooterCommand;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.ShiftRepository;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingRefusedException;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.booking.ReservationRule;
import pt.ua.hipereats.domain.fleet.DeliveryRadiusRule;
import pt.ua.hipereats.domain.fleet.RangeRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterStateChangeRefusedException;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.fleet.ScooterTypeRule;
import pt.ua.hipereats.domain.shift.Shift;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/** A courier reserves a scooter for a delivery (HE-33). The ports are in-memory fakes. */
class ReserveScooterServiceTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    private static final String RITA = "rita@example.test";
    private static final long RITA_ID = 1L;
    private static final long AVEIRO = 10L;
    private static final long ILHAVO = 20L;
    private static final long SHIFT_ID = 99L;
    private static final String ADDRESS = "Rua Direita 10, Aveiro";

    private final Map<String, UserAccount> accounts = new HashMap<>();
    private final InMemoryScooters scooters = new InMemoryScooters();
    private final List<Shift> shifts = new ArrayList<>();
    private final InMemoryDeliveryOrders orders = new InMemoryDeliveryOrders();
    private final InMemoryBookings bookings = new InMemoryBookings();
    private final Map<String, TelemetryReading> telemetry = new HashMap<>();
    /** Wide enough that the orders of the fake, all created at the same moment, stay open at every hour of the tests. */
    private static final Duration OPEN_FOR = Duration.ofDays(1);

    private Instant now = at("19:00");

    ReserveScooterServiceTest() {
        accounts.put(RITA, new UserAccount(RITA_ID, RITA, "Rita", Role.COURIER, AVEIRO, true, null));
        shifts.add(new Shift(SHIFT_ID, RITA_ID, at("18:00"), at("22:00")));
    }

    private static Instant at(String time) {
        return TODAY.atTime(LocalTime.parse(time)).atZone(LISBON).toInstant();
    }

    private ReserveScooterService service() {
        UserAccountRepository accountRepository = org.mockito.Mockito.mock(UserAccountRepository.class);
        org.mockito.Mockito.when(accountRepository.findByEmail(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(call -> Optional.ofNullable(accounts.get((String) call.getArgument(0))));
        ShiftRepository shiftRepository = (courierId, from, to) -> shifts.stream()
                .filter(s -> s.courierId() == courierId)
                .filter(s -> !s.startsAt().isBefore(from) && s.startsAt().isBefore(to))
                .toList();
        TelemetryRepository telemetryRepository = new TelemetryRepository() {
            @Override
            public Optional<TelemetryReading> findLatest(String scooterCode) {
                return Optional.ofNullable(telemetry.get(scooterCode));
            }

            @Override
            public void saveLatest(TelemetryReading reading) {
                telemetry.put(reading.scooterCode(), reading);
            }
        };
        return new ReserveScooterService(
                accountRepository,
                scooters,
                shiftRepository,
                bookings,
                orders,
                telemetryRepository,
                new RangeRule(new BigDecimal("25"), new BigDecimal("50"), new BigDecimal("1.2")),
                new ScooterTypeRule(new BigDecimal("2")),
                new DeliveryRadiusRule(new BigDecimal("3")),
                new ReservationRule(Duration.ofMinutes(15)),
                Clock.fixed(now, LISBON),
                TransactionOperations.withoutTransaction(),
                OPEN_FOR);
    }

    private void scooter(String code, ScooterType type, ScooterState state, long store, int battery) {
        scooters.add(new Scooter(code, type, state, store));
        telemetry.put(
                code,
                new TelemetryReading(code, now.atZone(LISBON).toOffsetDateTime(), battery, 40.64, -8.65, true, null));
    }

    private Booking reserve(String code, String distanceKm) {
        return service().reserve(RITA, new ReserveScooterCommand(code, orders.add(AVEIRO, ADDRESS, distanceKm)));
    }

    private static void assertRefusedBy(Runnable action, String rule) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        BookingRefusedException.class, e -> assertThat(e.rule()).isEqualTo(rule));
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR3: at the start of the shift, 18:00, the scooter is reserved")
    void whenAtTheStartOfTheShift_thenItIsReserved() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        now = at("18:00");

        assertThat(reserve("AV-01", "1").status()).isEqualTo(BookingStatus.RESERVED);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR3: one minute before the end of the shift, 21:59, the scooter is reserved")
    void whenOneMinuteBeforeTheEndOfTheShift_thenItIsReserved() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        now = at("21:59");

        assertThat(reserve("AV-01", "1").status()).isEqualTo(BookingStatus.RESERVED);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR14: a long-range scooter serves a delivery of 2.01 km")
    void whenLongRangeScooterDeliveryIsBeyondTwoKm_thenItIsReserved() {
        scooter("AV-10", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO, 100);

        assertThat(reserve("AV-10", "2.01").status()).isEqualTo(BookingStatus.RESERVED);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR1: a battery of 12 % covers a delivery of 2.5 km, the exact round trip with its margin")
    void whenBatteryCoversTheRoundTripExactly_thenItIsReserved() {
        scooter("AV-11", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO, 12);

        assertThat(reserve("AV-11", "2.5").status()).isEqualTo(BookingStatus.RESERVED);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName(
            "A courier on shift reserves an available scooter: the reservation is stored and the scooter is RESERVED")
    void whenCourierOnShiftReservesAnAvailableScooter_thenItIsReservedForThatDelivery() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);

        Booking reservation = reserve("AV-01", "1");

        assertThat(reservation.id()).isNotNull();
        assertThat(reservation.status()).isEqualTo(BookingStatus.RESERVED);
        assertThat(reservation.deliveryAddress()).isEqualTo(ADDRESS);
        assertThat(reservation.reservedAt()).isEqualTo(now);
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.RESERVED);
    }

    @Requirement("HE-33")
    @ParameterizedTest
    @CsvSource({"17:59", "22:00"})
    @DisplayName("BR3: outside the shift the scooter is not reserved")
    void whenOutsideTheShift_thenTheReservationIsRefused(String time) {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        now = at(time);

        assertRefusedBy(() -> reserve("AV-01", "1"), "BR3");
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR4: a courier with another active booking cannot reserve")
    void whenCourierHasAnotherActiveBooking_thenTheReservationIsRefused() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        scooter("AV-02", ScooterType.STANDARD, ScooterState.RESERVED, AVEIRO, 80);
        bookings.save(Booking.startUse(RITA_ID, "AV-02", ADDRESS, new BigDecimal("1"), SHIFT_ID, now));

        assertRefusedBy(() -> reserve("AV-01", "1"), "BR4");
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("A scooter that is not available cannot be reserved (409)")
    void whenScooterIsNotAvailable_thenItIsRefused() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.MAINTENANCE, AVEIRO, 80);

        assertThatThrownBy(() -> reserve("AV-01", "1")).isInstanceOf(ScooterStateChangeRefusedException.class);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR6: a courier cannot reserve a scooter of another store")
    void whenScooterBelongsToAnotherStore_thenItIsRefused() {
        scooter("IL-01", ScooterType.STANDARD, ScooterState.AVAILABLE, ILHAVO, 80);

        assertRefusedBy(() -> reserve("IL-01", "1"), "BR6");
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("An unknown scooter is not found")
    void whenScooterDoesNotExist_thenItIsNotFound() {
        assertThatThrownBy(() -> reserve("XX-99", "1")).isInstanceOf(ScooterNotFoundException.class);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR2: a delivery of 3.00 km, the edge of the radius, is reserved")
    void whenDeliveryIsOnTheEdgeOfTheRadius_thenItIsReserved() {
        scooter("AV-08", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO, 100);

        assertThat(reserve("AV-08", "3.00").status()).isEqualTo(BookingStatus.RESERVED);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR2: a delivery of 3.01 km, beyond the radius, is refused")
    void whenDeliveryIsBeyondTheRadius_thenItIsRefused() {
        scooter("AV-08", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO, 100);

        assertRefusedBy(() -> reserve("AV-08", "3.01"), "BR2");
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR14: a standard scooter serves a delivery of 2.00 km")
    void whenStandardScooterDeliveryIsWithinTwoKm_thenItIsReserved() {
        scooter("AV-09", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 100);

        assertThat(reserve("AV-09", "2.00").status()).isEqualTo(BookingStatus.RESERVED);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR14: a standard scooter refuses a delivery of 2.01 km")
    void whenStandardScooterDeliveryIsBeyondTwoKm_thenItIsRefused() {
        scooter("AV-09", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 100);

        assertRefusedBy(() -> reserve("AV-09", "2.01"), "BR14");
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR1: the battery must cover the round trip with its margin")
    void whenBatteryIsNotEnoughForTheDelivery_thenItIsRefused() {
        scooter("AV-08", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO, 14);

        assertRefusedBy(() -> reserve("AV-08", "3"), "BR1");
        assertThat(scooters.state("AV-08")).isEqualTo(ScooterState.AVAILABLE);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR5: a reservation past its validity no longer counts for BR4, so the courier can reserve")
    void whenTheOtherReservationIsPastItsValidity_thenItExpiresAndTheNewReservationIsMade() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        scooter("AV-02", ScooterType.STANDARD, ScooterState.RESERVED, AVEIRO, 80);
        Booking expired = bookings.save(
                Booking.reservation(RITA_ID, "AV-02", ADDRESS, new BigDecimal("1"), SHIFT_ID, at("18:50")));
        now = at("19:05:01");

        assertThat(reserve("AV-01", "1").status()).isEqualTo(BookingStatus.RESERVED);
        assertThat(bookings.findById(expired.id()).orElseThrow().status()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(scooters.state("AV-02")).isEqualTo(ScooterState.AVAILABLE);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR5: the courier's expired reservation of this same scooter releases it, so it can be reserved")
    void whenTheExpiredReservationIsOfTheSameScooter_thenTheScooterIsReservedAgain() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.RESERVED, AVEIRO, 80);
        bookings.save(Booking.reservation(RITA_ID, "AV-01", ADDRESS, new BigDecimal("1"), SHIFT_ID, at("18:50")));
        now = at("19:06");

        assertThat(reserve("AV-01", "1").status()).isEqualTo(BookingStatus.RESERVED);
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.RESERVED);
    }

    @Requirement("HE-483")
    @Test
    @DisplayName("BR5: the reservation keeps the end it is made with, now plus the validity")
    void whenTheScooterIsReserved_thenTheEndOfTheReservationIsKept() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        now = at("19:00");

        Booking reservation = reserve("AV-01", "1");

        assertThat(reservation.reservedUntil()).isEqualTo(at("19:15"));
        assertThat(bookings.findById(reservation.id()).orElseThrow().reservedUntil())
                .isEqualTo(at("19:15"));
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR4: a reservation still within its validity at 19:05:00 still counts, so the courier is refused")
    void whenTheOtherReservationIsStillValid_thenTheReservationIsRefused() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        scooter("AV-02", ScooterType.STANDARD, ScooterState.RESERVED, AVEIRO, 80);
        bookings.save(Booking.reservation(RITA_ID, "AV-02", ADDRESS, new BigDecimal("1"), SHIFT_ID, at("18:50")));
        now = at("19:05");

        assertRefusedBy(() -> reserve("AV-01", "1"), "BR4");
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
    }

    /** Test fakes, as in StartUseServiceTest. */
    /** HE-215: a reservation is for a delivery order of the courier's store, with the platform's distance. */
    @Nested
    @Requirement("HE-215")
    class DeliveryOrders {

        @Test
        void whenTheScooterIsReservedForAnOrder_thenTheReservationHasItsDeliveryAndHoldsTheOrder() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
            long order = orders.add(AVEIRO, "Rua de Aveiro 5", "1.75");

            Booking reservation = service().reserve(RITA, new ReserveScooterCommand("AV-01", order));

            assertThat(reservation.deliveryAddress()).isEqualTo("Rua de Aveiro 5");
            assertThat(reservation.deliveryDistanceKm()).isEqualByComparingTo("1.75");
            assertThat(orders.bookingOf(order)).contains(reservation.id());
        }

        @Test
        void whenTheOrderDoesNotExist_thenTheReservationIsRefused() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);

            assertThatThrownBy(() -> service().reserve(RITA, new ReserveScooterCommand("AV-01", 999L)))
                    .isInstanceOf(OrderNotFoundException.class);
            assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
        }

        @Test
        void whenTheOrderIsOfAnotherStore_thenTheReservationIsRefused() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
            long order = orders.add(ILHAVO, ADDRESS, "1");

            assertThatThrownBy(() -> service().reserve(RITA, new ReserveScooterCommand("AV-01", order)))
                    .isInstanceOf(OrderOfAnotherStoreException.class);
        }

        @Test
        void whenTheOrderIsOlderThanTheOpenWindow_thenTheReservationIsRefused() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
            long order = orders.add(AVEIRO, ADDRESS, "1", now.minus(OPEN_FOR).minusSeconds(1));

            assertThatThrownBy(() -> service().reserve(RITA, new ReserveScooterCommand("AV-01", order)))
                    .isInstanceOf(OrderClosedException.class);
            assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
        }

        @Test
        void whenTheOrderWasCreatedExactlyAtTheStartOfTheOpenWindow_thenTheReservationIsAccepted() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
            long order = orders.add(AVEIRO, ADDRESS, "1", now.minus(OPEN_FOR));

            assertThat(service().reserve(RITA, new ReserveScooterCommand("AV-01", order)))
                    .isNotNull();
        }

        @Test
        void whenAnotherBookingHoldsTheOrder_thenTheReservationIsRefused() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
            long order = orders.add(AVEIRO, ADDRESS, "1");
            orders.assign(order, 500L);

            assertThatThrownBy(() -> service().reserve(RITA, new ReserveScooterCommand("AV-01", order)))
                    .isInstanceOf(OrderAlreadyTakenException.class);
            assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
        }
    }

    private static final class InMemoryScooters implements ScooterRepository {
        private final Map<String, Scooter> byCode = new HashMap<>();

        ScooterState state(String code) {
            return byCode.get(code).state();
        }

        @Override
        public void add(Scooter scooter) {
            byCode.put(scooter.code(), scooter);
        }

        @Override
        public Optional<Scooter> findByCode(String code) {
            return Optional.ofNullable(byCode.get(code));
        }

        @Override
        public List<Scooter> findByStore(long storeId) {
            return byCode.values().stream().filter(s -> s.storeId() == storeId).toList();
        }

        @Override
        public List<Scooter> findByStoreAndState(long storeId, ScooterState state) {
            return findByStore(storeId).stream().filter(s -> s.state() == state).toList();
        }

        @Override
        public Optional<Scooter> findAndLock(String code) {
            return findByCode(code);
        }

        @Override
        public void update(Scooter scooter, ScooterState from) {
            if (byCode.get(scooter.code()).state() != from) {
                throw new IllegalStateException("not " + from);
            }
            byCode.put(scooter.code(), scooter);
        }
    }

    private static final class InMemoryBookings implements BookingRepository {
        private final Map<Long, Booking> byId = new HashMap<>();
        private long nextId = 1;

        @Override
        public Optional<Booking> findActiveByCourier(long courierId) {
            return byId.values().stream()
                    .filter(b -> b.courierId() == courierId && b.isActive())
                    .findFirst();
        }

        @Override
        public Optional<Booking> findInUseByScooter(String scooterCode) {
            return Optional.empty();
        }

        @Override
        public List<Booking> findReservations() {
            return byId.values().stream()
                    .filter(b -> b.status() == BookingStatus.RESERVED)
                    .toList();
        }

        @Override
        public Optional<Booking> findById(long id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public Optional<Booking> findByIdAgain(long id) {
            return findById(id);
        }

        @Override
        public Booking save(Booking booking) {
            Booking saved = booking.id() == null ? booking.withId(nextId++) : booking;
            byId.put(saved.id(), saved);
            return saved;
        }
    }
}
