package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.fleet.LowBatteryRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/** The courier is alerted when the battery of the use reaches the alert level (HE-199). Fake ports. */
class LowBatteryAlertServiceTest {

    private static final Instant STARTED = Instant.parse("2026-12-13T19:00:00Z");
    private static final Instant READ_AT = STARTED.plusSeconds(600);

    private final InMemoryScooters scooters = new InMemoryScooters();
    private final InMemoryBookings bookings = new InMemoryBookings();
    private final LowBatteryAlertService service =
            new LowBatteryAlertService(scooters, bookings, new LowBatteryRule(15));

    private void useInProgress() {
        scooters.put("AV-01", ScooterState.IN_USE);
        bookings.byId.put(
                7L,
                new Booking(
                        7L, 3L, "AV-01", BookingStatus.IN_USE, "Rua Direita 10", BigDecimal.ONE, 9L, null, STARTED));
    }

    private Booking use() {
        return bookings.byId.get(7L);
    }

    @Test
    @Requirement("HE-199")
    @DisplayName("BR8: a use whose battery is at 16 % is not alerted")
    void whenTheBatteryOfTheUseIs16Percent_thenThereIsNoAlert() {
        useInProgress();

        service.alert("AV-01", 16, READ_AT);

        assertThat(use().hasLowBatteryAlert()).isFalse();
        assertThat(bookings.saved).isEmpty();
    }

    @Test
    @Requirement("HE-199")
    @DisplayName("BR8: a use whose battery reaches 15 % is alerted")
    void whenTheBatteryOfTheUseIs15Percent_thenTheUseIsAlerted() {
        useInProgress();

        service.alert("AV-01", 15, READ_AT);

        assertThat(use().lowBatteryAt()).isEqualTo(READ_AT);
        assertThat(scooters.locked).containsExactly("AV-01");
    }

    @Test
    @Requirement("HE-199")
    @DisplayName("BR8: the low-battery alert is raised once per use")
    void whenTheBatteryIsLowAgain_thenTheFirstAlertIsKeptAndNothingIsStored() {
        useInProgress();
        service.alert("AV-01", 15, READ_AT);
        bookings.saved.clear();

        service.alert("AV-01", 10, READ_AT.plusSeconds(60));

        assertThat(use().lowBatteryAt()).isEqualTo(READ_AT);
        assertThat(bookings.saved).isEmpty();
    }

    @Test
    @Requirement("HE-199")
    void whenTheLowReadingWasTakenBeforeTheUseStarted_thenThereIsNoAlert() {
        useInProgress();

        service.alert("AV-01", 15, STARTED.minusSeconds(1));

        assertThat(use().hasLowBatteryAlert()).isFalse();
    }

    @Test
    @Requirement("HE-199")
    void whenTheScooterIsNotInUse_thenNothingIsStored() {
        scooters.put("AV-01", ScooterState.AVAILABLE);

        service.alert("AV-01", 5, READ_AT);

        assertThat(bookings.saved).isEmpty();
        assertThat(scooters.locked).isEmpty();
    }

    @Test
    @Requirement("HE-199")
    void whenTheUseEndedMeanwhile_thenTheEndedUseIsNotChanged() {
        useInProgress();
        bookings.endWhenLocked = true;

        service.alert("AV-01", 15, READ_AT);

        assertThat(use().status()).isEqualTo(BookingStatus.ENDED);
        assertThat(use().hasLowBatteryAlert()).isFalse();
    }

    private static final class InMemoryBookings implements BookingRepository {
        private final Map<Long, Booking> byId = new HashMap<>();
        private final List<Booking> saved = new ArrayList<>();
        /** Simulates a use ended by a concurrent request after it was first read. */
        private boolean endWhenLocked;

        @Override
        public Optional<Booking> findActiveByCourier(long courierId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Booking> findById(long id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public Optional<Booking> findByIdAgain(long id) {
            if (endWhenLocked) {
                byId.computeIfPresent(id, (key, booking) -> booking.end(READ_AT, BigDecimal.ZERO));
            }
            return findById(id);
        }

        @Override
        public List<Booking> findReservations() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Booking> findInUseByScooter(String scooterCode) {
            return byId.values().stream()
                    .filter(b -> b.status() == BookingStatus.IN_USE
                            && b.scooterCode().equals(scooterCode))
                    .findFirst();
        }

        @Override
        public Booking save(Booking booking) {
            byId.put(booking.id(), booking);
            saved.add(booking);
            return booking;
        }
    }

    private static final class InMemoryScooters implements ScooterRepository {
        private final Map<String, Scooter> byCode = new HashMap<>();
        private final List<String> locked = new ArrayList<>();

        void put(String code, ScooterState state) {
            add(new Scooter(code, ScooterType.STANDARD, state, 1L));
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
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Scooter> findByStoreAndState(long storeId, ScooterState state) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Scooter> findAndLock(String code) {
            locked.add(code);
            return findByCode(code);
        }

        @Override
        public void update(Scooter scooter, ScooterState from) {
            byCode.put(scooter.code(), scooter);
        }
    }
}
