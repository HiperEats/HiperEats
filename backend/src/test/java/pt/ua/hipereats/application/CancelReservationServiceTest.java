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
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingNotFoundException;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.booking.ReservationNoLongerActiveException;
import pt.ua.hipereats.domain.booking.ReservationRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/** A courier cancels their own reservation (HE-38, BR5). The ports are in-memory fakes. */
@Requirement("HE-38")
class CancelReservationServiceTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    private static final String RITA = "rita@example.test";
    private static final String OTHER = "other@example.test";
    private static final long RITA_ID = 1L;
    private static final long OTHER_ID = 2L;
    private static final long AVEIRO = 10L;
    private static final long SHIFT_ID = 99L;
    private static final String ADDRESS = "Rua Direita 10, Aveiro";

    private final InMemoryScooters scooters = new InMemoryScooters();
    private final InMemoryBookings bookings = new InMemoryBookings();

    private static Instant at(String time) {
        return TODAY.atTime(LocalTime.parse(time)).atZone(LISBON).toInstant();
    }

    private static UserAccountRepository accountRepository() {
        Map<String, UserAccount> accounts = Map.of(
                RITA, new UserAccount(RITA_ID, RITA, "Rita", Role.COURIER, AVEIRO, true, null),
                OTHER, new UserAccount(OTHER_ID, OTHER, "Other", Role.COURIER, AVEIRO, true, null));
        UserAccountRepository repository = Mockito.mock(UserAccountRepository.class);
        Mockito.when(repository.findByEmail(ArgumentMatchers.anyString()))
                .thenAnswer(call -> Optional.ofNullable(accounts.get((String) call.getArgument(0))));
        return repository;
    }

    private CancelReservationService service(Instant now) {
        return new CancelReservationService(
                accountRepository(),
                scooters,
                bookings,
                new ReservationRule(Duration.ofMinutes(15)),
                Clock.fixed(now, LISBON),
                TransactionOperations.withoutTransaction());
    }

    /** A reservation made at 19:00 for scooter {@code code} by the courier {@code courierId}, stored. */
    private Booking reservation(long courierId, String code) {
        scooters.add(new Scooter(code, ScooterType.STANDARD, ScooterState.RESERVED, AVEIRO));
        return bookings.save(Booking.reservation(courierId, code, ADDRESS, new BigDecimal("1"), SHIFT_ID, at("19:00")));
    }

    @Test
    @DisplayName("BR5: a reservation cancelled at the last minute of its validity is cancelled and frees its scooter")
    void whenCancelledAtTheEndOfItsValidity_thenTheBookingIsCancelledAndTheScooterIsAvailable() {
        Booking reservation = reservation(RITA_ID, "AV-01");

        service(at("19:15:00")).cancel(RITA, reservation.id());

        assertThat(bookings.findById(reservation.id()).orElseThrow().status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
    }

    @Test
    @DisplayName("BR5: a reservation cancelled one second after its validity is refused and keeps its scooter")
    void whenCancelledAfterItsValidity_thenItIsRefusedAndTheScooterStaysReserved() {
        Booking reservation = reservation(RITA_ID, "AV-01");

        assertThatThrownBy(() -> service(at("19:15:01")).cancel(RITA, reservation.id()))
                .isInstanceOf(ReservationNoLongerActiveException.class);

        assertThat(bookings.findById(reservation.id()).orElseThrow().status()).isEqualTo(BookingStatus.RESERVED);
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.RESERVED);
    }

    @Test
    @DisplayName("BR5: a reservation that already became a use cannot be cancelled and the use goes on")
    void whenItAlreadyBecameAUse_thenItIsRefusedAndTheUseGoesOn() {
        Booking reservation = reservation(RITA_ID, "AV-01");
        Booking use = bookings.save(reservation.startUse(SHIFT_ID, at("19:05")));
        scooters.update(new Scooter("AV-01", ScooterType.STANDARD, ScooterState.IN_USE, AVEIRO), ScooterState.RESERVED);

        assertThatThrownBy(() -> service(at("19:10")).cancel(RITA, use.id()))
                .isInstanceOf(ReservationNoLongerActiveException.class);

        assertThat(bookings.findById(use.id()).orElseThrow().status()).isEqualTo(BookingStatus.IN_USE);
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.IN_USE);
    }

    @Test
    void whenTheBookingDoesNotExist_thenItIsNotFound() {
        assertThatThrownBy(() -> service(at("19:10")).cancel(RITA, 404L)).isInstanceOf(BookingNotFoundException.class);
    }

    @Test
    void whenTheReservationIsAnotherCouriers_thenItIsForbiddenAndStaysReserved() {
        Booking reservation = reservation(OTHER_ID, "AV-01");

        assertThatThrownBy(() -> service(at("19:10")).cancel(RITA, reservation.id()))
                .isInstanceOf(BookingOfAnotherCourierException.class);

        assertThat(bookings.findById(reservation.id()).orElseThrow().status()).isEqualTo(BookingStatus.RESERVED);
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.RESERVED);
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
            return new ArrayList<>(byId.values().stream()
                    .filter(b -> b.status() == BookingStatus.RESERVED)
                    .toList());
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
