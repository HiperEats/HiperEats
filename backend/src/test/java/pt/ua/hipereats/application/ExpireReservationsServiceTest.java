package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.booking.ReservationRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/** A reservation that is not used within its validity is released (HE-33, BR5). The ports are fakes. */
class ExpireReservationsServiceTest {

    private static final Instant RESERVED_AT = Instant.parse("2026-12-07T19:00:00Z");
    private static final long AVEIRO = 10L;

    private final InMemoryScooters scooters = new InMemoryScooters();
    private final InMemoryBookings bookings = new InMemoryBookings();

    private ExpireReservationsService service(Instant now) {
        return new ExpireReservationsService(
                scooters,
                bookings,
                new ReservationRule(Duration.ofMinutes(15)),
                Clock.fixed(now, ZoneOffset.UTC),
                TransactionOperations.withoutTransaction());
    }

    private Booking reservationOf(String code) {
        scooters.add(new Scooter(code, ScooterType.STANDARD, ScooterState.RESERVED, AVEIRO));
        return bookings.save(
                Booking.reservation(1L, code, "Rua Direita 10, Aveiro", new BigDecimal("1"), 9L, RESERVED_AT));
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR5: a reservation not used after 15 min expires and its scooter is available again")
    void whenReservationIsNotUsedInTime_thenItExpiresAndTheScooterIsAvailable() {
        Booking reservation = reservationOf("AV-01");

        int released = service(RESERVED_AT.plusSeconds(15 * 60 + 1)).expireReservations();

        assertThat(released).isEqualTo(1);
        assertThat(bookings.findById(reservation.id()).orElseThrow().status()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.AVAILABLE);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR5: at the last moment of the validity the reservation is still held")
    void whenReservationIsStillValid_thenItIsKept() {
        Booking reservation = reservationOf("AV-01");

        int released = service(RESERVED_AT.plusSeconds(15 * 60)).expireReservations();

        assertThat(released).isZero();
        assertThat(bookings.findById(reservation.id()).orElseThrow().status()).isEqualTo(BookingStatus.RESERVED);
        assertThat(scooters.state("AV-01")).isEqualTo(ScooterState.RESERVED);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR5: a reservation that became a use is not touched")
    void whenReservationBecameAUse_thenItIsNotReleased() {
        scooters.add(new Scooter("AV-02", ScooterType.STANDARD, ScooterState.IN_USE, AVEIRO));
        Booking use = bookings.save(
                Booking.startUse(1L, "AV-02", "Rua Direita 10, Aveiro", new BigDecimal("1"), 9L, RESERVED_AT));

        int released = service(RESERVED_AT.plusSeconds(60 * 60)).expireReservations();

        assertThat(released).isZero();
        assertThat(bookings.findById(use.id()).orElseThrow().status()).isEqualTo(BookingStatus.IN_USE);
        assertThat(scooters.state("AV-02")).isEqualTo(ScooterState.IN_USE);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR5: a reservation used after the listing is re-read and not released")
    void whenReservationWasUsedAfterBeingListed_thenItIsNotReleased() {
        Booking listed = reservationOf("AV-05");
        bookings.listReservations(listed);
        bookings.save(listed.startUse(9L, RESERVED_AT.plusSeconds(60)));
        scooters.update(new Scooter("AV-05", ScooterType.STANDARD, ScooterState.IN_USE, AVEIRO), ScooterState.RESERVED);

        int released = service(RESERVED_AT.plusSeconds(16 * 60)).expireReservations();

        assertThat(released).isZero();
        assertThat(bookings.findById(listed.id()).orElseThrow().status()).isEqualTo(BookingStatus.IN_USE);
        assertThat(scooters.state("AV-05")).isEqualTo(ScooterState.IN_USE);
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR5: a reservation whose scooter is missing does not stop the other expirations")
    void whenOneReservationFails_thenTheOthersStillExpire() {
        Booking missingScooter = bookings.save(
                Booking.reservation(1L, "AV-06", "Rua Direita 10, Aveiro", new BigDecimal("1"), 9L, RESERVED_AT));
        Booking expiring = reservationOf("AV-07");
        bookings.listReservations(missingScooter, expiring);

        int released = service(RESERVED_AT.plusSeconds(16 * 60)).expireReservations();

        assertThat(released).isEqualTo(1);
        assertThat(bookings.findById(expiring.id()).orElseThrow().status()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(scooters.state("AV-07")).isEqualTo(ScooterState.AVAILABLE);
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
        private List<Booking> listed;

        /** Makes findReservations() return this listing, as if it was read before a concurrent change. */
        void listReservations(Booking... reservations) {
            listed = List.of(reservations);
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
            if (listed != null) {
                return new ArrayList<>(listed);
            }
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
