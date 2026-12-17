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
import pt.ua.hipereats.application.port.in.StartUseCommand;
import pt.ua.hipereats.application.port.in.UnlockScooterUseCase;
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

/** A courier starts a use of a scooter (HE-32). The ports are in-memory fakes. */
@Requirement("HE-32")
class StartUseServiceTest {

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
    private final List<String> unlocked = new ArrayList<>();
    /** Wide enough that the orders of the fake, all created at the same moment, stay open at every hour of the tests. */
    private static final Duration OPEN_FOR = Duration.ofDays(1);

    private Instant now = at("19:40");
    private boolean commandsFail;

    StartUseServiceTest() {
        accounts.put(RITA, new UserAccount(RITA_ID, RITA, "Rita", Role.COURIER, AVEIRO, true, null));
        shifts.add(new Shift(SHIFT_ID, RITA_ID, at("18:00"), at("22:00")));
    }

    private static Instant at(String time) {
        return TODAY.atTime(LocalTime.parse(time)).atZone(LISBON).toInstant();
    }

    private StartUseService service() {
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
        UnlockScooterUseCase commands = code -> {
            if (commandsFail) {
                throw new IllegalStateException("broker down");
            }
            unlocked.add(code);
        };
        return new StartUseService(
                accountRepository,
                scooters,
                shiftRepository,
                bookings,
                orders,
                telemetryRepository,
                commands,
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

    private Booking start(String code, String distanceKm) {
        return service()
                .start(
                        RITA,
                        distanceKm == null
                                ? new StartUseCommand(code, null)
                                : new StartUseCommand(code, orders.add(AVEIRO, ADDRESS, distanceKm)));
    }

    private static void assertRefusedBy(Runnable action, String rule) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        BookingRefusedException.class, e -> assertThat(e.rule()).isEqualTo(rule));
    }

    @Test
    @DisplayName("BR12: the use starts, the scooter is in use and the platform sends it the unlock command")
    void whenCourierOnShiftStartsAUseOfAnAvailableScooter_thenTheUseStartsAndTheScooterIsUnlocked() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);

        Booking use = start("AV-01", "1");

        assertThat(use.id()).isNotNull();
        assertThat(use.status()).isEqualTo(BookingStatus.IN_USE);
        assertThat(use.deliveryAddress()).isEqualTo(ADDRESS);
        assertThat(use.deliveryDistanceKm()).isEqualByComparingTo("1");
        assertThat(use.shiftId()).isEqualTo(SHIFT_ID);
        assertThat(use.startedAt()).isEqualTo(now);
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.IN_USE);
        assertThat(unlocked).containsExactly("AV-01");
    }

    @Nested
    class Shifts {

        @ParameterizedTest
        @CsvSource({"18:00", "21:59"})
        @DisplayName("BR3: a use starts from the start of the shift to just before its end")
        void whenInsideTheShift_thenTheUseStarts(String time) {
            now = at(time);
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);

            assertThat(start("AV-01", "1").status()).isEqualTo(BookingStatus.IN_USE);
        }

        @ParameterizedTest
        @CsvSource({"17:59", "22:00"})
        @DisplayName("BR3: a use is refused outside the shift")
        void whenOutsideTheShift_thenTheUseIsRefused(String time) {
            now = at(time);
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);

            assertRefusedBy(() -> start("AV-01", "1"), "BR3");
            assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
            assertThat(unlocked).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource({"IN_USE", "RESERVED"})
    @DisplayName("BR4: a courier with another active booking cannot start a use")
    void whenCourierHasAnotherActiveBooking_thenTheUseIsRefusedAndTheScooterStaysAvailable(BookingStatus status) {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        bookings.save(new Booking(
                null,
                RITA_ID,
                "AV-02",
                status,
                ADDRESS,
                BigDecimal.ONE,
                SHIFT_ID,
                now.minusSeconds(60),
                status == BookingStatus.IN_USE ? now.minusSeconds(60) : null));

        assertRefusedBy(() -> start("AV-01", "1"), "BR4");
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
    }

    @Nested
    class Reservations {

        private void reservedByRita(Instant reservedAt) {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.RESERVED, AVEIRO, 80);
            bookings.save(new Booking(
                    null,
                    RITA_ID,
                    "AV-01",
                    BookingStatus.RESERVED,
                    ADDRESS,
                    new BigDecimal("1.5"),
                    SHIFT_ID,
                    reservedAt,
                    null));
        }

        @Test
        @DisplayName("BR5, BR12: the courier who holds the reservation starts the use and the scooter is unlocked")
        void whenCourierHoldsAValidReservation_thenItsUseStartsWithTheReservedDelivery() {
            reservedByRita(now.minus(Duration.ofMinutes(10)));

            Booking use = start("AV-01", null);

            assertThat(use.status()).isEqualTo(BookingStatus.IN_USE);
            assertThat(use.deliveryDistanceKm()).isEqualByComparingTo("1.5");
            assertThat(use.startedAt()).isEqualTo(now);
            assertThat(bookings.all()).hasSize(1);
            assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.IN_USE);
            assertThat(unlocked).containsExactly("AV-01");
        }

        @Test
        @DisplayName("BR5: a reservation that has expired does not let its use start, and says so")
        void whenTheReservationHasExpired_thenTheCourierIsToldItExpired() {
            reservedByRita(now.minus(Duration.ofMinutes(15)).minusSeconds(1));

            assertThatThrownBy(() -> start("AV-01", null))
                    .isInstanceOf(ReservationExpiredException.class)
                    .hasMessageContaining("expired");
            assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.RESERVED);
            assertThat(unlocked).isEmpty();
        }

        @Test
        @DisplayName(
                "BR5, BR4: an expired reservation of another scooter is expired first, so it does not block a new use")
        void whenTheCourierHoldsAnExpiredReservationOfAnotherScooter_thenTheNewUseStartsAndTheOldScooterIsReleased() {
            reservedByRita(now.minus(Duration.ofMinutes(15)).minusSeconds(1));
            scooter("AV-02", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);

            Booking use = start("AV-02", "1");

            assertThat(use.status()).isEqualTo(BookingStatus.IN_USE);
            assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
            assertThat(scooters.state("AV-02")).isEqualTo(ScooterState.IN_USE);
            assertThat(bookings.all())
                    .extracting(Booking::status)
                    .containsExactlyInAnyOrder(BookingStatus.EXPIRED, BookingStatus.IN_USE);
            assertThat(unlocked).containsExactly("AV-02");
        }

        @Test
        void whenTheUseOfTheReservationSendsADelivery_thenItIsRefusedInsteadOfIgnored() {
            reservedByRita(now.minus(Duration.ofMinutes(10)));

            assertThatThrownBy(() -> start("AV-01", "2")).isInstanceOf(DeliveryNotAllowedException.class);
            assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.RESERVED);
            assertThat(unlocked).isEmpty();
        }

        @Test
        void whenAnotherCourierReservedTheScooter_thenItIsNotAvailable() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.RESERVED, AVEIRO, 80);
            bookings.save(new Booking(
                    null,
                    2L,
                    "AV-01",
                    BookingStatus.RESERVED,
                    ADDRESS,
                    BigDecimal.ONE,
                    SHIFT_ID,
                    now.minusSeconds(60),
                    null));

            assertThatThrownBy(() -> start("AV-01", "1")).isInstanceOf(ScooterStateChangeRefusedException.class);
        }
    }

    @ParameterizedTest
    @CsvSource({"3, 15, true", "3, 14, false", "2.5, 12, true", "2.5, 11, false"})
    @DisplayName("BR1: the range must cover 2 x distance x 1.2")
    void whenTheBatteryIsOrIsNotEnough_thenTheUseStartsOrIsRefused(String distance, int battery, boolean starts) {
        scooter("AV-08", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO, battery);

        if (starts) {
            assertThat(start("AV-08", distance).status()).isEqualTo(BookingStatus.IN_USE);
        } else {
            assertRefusedBy(() -> start("AV-08", distance), "BR1");
        }
    }

    @Test
    @DisplayName("BR1: a scooter that has not reported its battery cannot start a use")
    void whenTheScooterHasNoTelemetry_thenTheUseIsRefused() {
        scooters.add(new Scooter("AV-08", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO));

        assertRefusedBy(() -> start("AV-08", "1"), "BR1");
    }

    @ParameterizedTest
    @CsvSource({"3.00, true", "3.01, false"})
    @DisplayName("BR2: the delivery must be within 3 km of the store")
    void whenTheDeliveryIsInsideOrOutsideTheRadius_thenTheUseStartsOrIsRefused(String distance, boolean starts) {
        scooter("AV-08", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO, 100);

        if (starts) {
            assertThat(start("AV-08", distance).status()).isEqualTo(BookingStatus.IN_USE);
        } else {
            assertRefusedBy(() -> start("AV-08", distance), "BR2");
        }
    }

    @ParameterizedTest
    @CsvSource({"STANDARD, 2.00, true", "STANDARD, 2.01, false", "LONG_RANGE, 2.01, true"})
    @DisplayName("BR14: a standard scooter serves deliveries up to 2 km")
    void whenTheScooterTypeServesOrNotTheDistance_thenTheUseStartsOrIsRefused(
            ScooterType type, String distance, boolean starts) {
        scooter("AV-09", type, ScooterState.AVAILABLE, AVEIRO, 100);

        if (starts) {
            assertThat(start("AV-09", distance).status()).isEqualTo(BookingStatus.IN_USE);
        } else {
            assertRefusedBy(() -> start("AV-09", distance), "BR14");
        }
    }

    @Test
    void whenTheScooterIsInMaintenance_thenItIsNotAvailable() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.MAINTENANCE, AVEIRO, 80);

        assertThatThrownBy(() -> start("AV-01", "1")).isInstanceOf(ScooterStateChangeRefusedException.class);
    }

    @Test
    @DisplayName("BR6: a courier cannot use a scooter of another store")
    void whenTheScooterBelongsToAnotherStore_thenTheUseIsRefused() {
        scooter("IL-01", ScooterType.STANDARD, ScooterState.AVAILABLE, ILHAVO, 80);

        assertRefusedBy(() -> start("IL-01", "1"), "BR6");
        assertThat(scooters.state("IL-01")).isEqualTo(ScooterState.AVAILABLE);
    }

    @Test
    void whenTheScooterDoesNotExist_thenItIsNotFound() {
        assertThatThrownBy(() -> start("XX-99", "1")).isInstanceOf(ScooterNotFoundException.class);
    }

    @Test
    void whenANewUseHasNoDeliveryDistance_thenTheRequestIsInvalid() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);

        assertThatThrownBy(() -> start("AV-01", null)).isInstanceOf(DeliveryRequiredException.class);
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
    }

    @Test
    @DisplayName("BR12: a failure to send the unlock command does not undo the use")
    void whenTheUnlockCommandCannotBeSent_thenTheUseIsStillStarted() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        commandsFail = true;

        Booking use = start("AV-01", "1");

        assertThat(use.status()).isEqualTo(BookingStatus.IN_USE);
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.IN_USE);
    }

    @Test
    void whenTheCourierReadsTheirOwnUse_thenItIsFoundButAnotherCouriersIsNot() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        Booking use = start("AV-01", "1");
        Booking other = bookings.save(
                new Booking(null, 2L, "AV-02", BookingStatus.IN_USE, ADDRESS, BigDecimal.ONE, SHIFT_ID, null, now));

        assertThat(service().findForCourier(RITA, use.id())).contains(use);
        assertThat(service().findForCourier(RITA, other.id())).isEmpty();
        assertThat(service().findForCourier("nobody@example.test", use.id())).isEmpty();
    }

    @Test
    void whenTheUseIsRefused_thenNoUnlockCommandIsSent() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 1);

        assertRefusedBy(() -> start("AV-01", "1"), "BR1");
        assertThat(unlocked).isEmpty();
        assertThat(bookings.all()).isEmpty();
    }

    /** HE-215: the delivery of a use is a delivery order of the courier's store, with the platform's distance. */
    @Nested
    @Requirement("HE-215")
    class DeliveryOrders {

        @Test
        void whenTheUseStartsForAnOrder_thenItHasTheOrdersAddressAndDistanceAndHoldsTheOrder() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
            long order = orders.add(AVEIRO, "Rua de Aveiro 5", "1.75");

            Booking use = service().start(RITA, new StartUseCommand("AV-01", order));

            assertThat(use.deliveryAddress()).isEqualTo("Rua de Aveiro 5");
            assertThat(use.deliveryDistanceKm()).isEqualByComparingTo("1.75");
            assertThat(orders.bookingOf(order)).contains(use.id());
        }

        @Test
        void whenTheOrderDoesNotExist_thenTheUseIsRefusedAndTheScooterStaysAvailable() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);

            assertThatThrownBy(() -> service().start(RITA, new StartUseCommand("AV-01", 999L)))
                    .isInstanceOf(OrderNotFoundException.class);
            assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
            assertThat(unlocked).isEmpty();
        }

        @Test
        void whenTheOrderIsOfAnotherStore_thenTheUseIsRefused() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
            long order = orders.add(ILHAVO, ADDRESS, "1");

            assertThatThrownBy(() -> service().start(RITA, new StartUseCommand("AV-01", order)))
                    .isInstanceOf(OrderOfAnotherStoreException.class);
            assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
        }

        @Test
        void whenTheOrderIsOlderThanTheOpenWindow_thenTheUseIsRefused() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
            long order = orders.add(AVEIRO, ADDRESS, "1", now.minus(OPEN_FOR).minusSeconds(1));

            assertThatThrownBy(() -> service().start(RITA, new StartUseCommand("AV-01", order)))
                    .isInstanceOf(OrderClosedException.class);
            assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
        }

        @Test
        void whenTheOrderWasCreatedExactlyAtTheStartOfTheOpenWindow_thenTheUseIsAccepted() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
            long order = orders.add(AVEIRO, ADDRESS, "1", now.minus(OPEN_FOR));

            assertThat(service().start(RITA, new StartUseCommand("AV-01", order)))
                    .isNotNull();
        }

        @Test
        void whenAnotherBookingHoldsTheOrder_thenTheUseIsRefused() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
            long order = orders.add(AVEIRO, ADDRESS, "1");
            orders.assign(order, 500L);

            assertThatThrownBy(() -> service().start(RITA, new StartUseCommand("AV-01", order)))
                    .isInstanceOf(OrderAlreadyTakenException.class);
            assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
        }

        @Test
        void whenNoOrderIsSentForAScooterNotReserved_thenTheUseIsRefused() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);

            assertThatThrownBy(() -> service().start(RITA, new StartUseCommand("AV-01", null)))
                    .isInstanceOf(DeliveryRequiredException.class);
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

        List<Booking> all() {
            return List.copyOf(byId.values());
        }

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
