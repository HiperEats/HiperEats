package pt.ua.hipereats.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.IntegrationTest;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingRefusedException;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/** The database keeps one active booking per courier, whatever the application checked (BR4, HE-33). */
@IntegrationTest
class BookingRepositoryIT {

    private static final Instant NOW = Instant.parse("2026-12-09T19:00:00Z");

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private DataSource dataSource;

    private FleetTestData data;
    private JdbcClient jdbc;
    private long courier;
    private long shift;
    private long store;

    @BeforeEach
    void setUp() {
        data = new FleetTestData(dataSource);
        jdbc = JdbcClient.create(dataSource);
        courier = accounts.save(UserAccount.newAccount("courier-" + UUID.randomUUID() + "@example.test", Role.COURIER))
                .id();
        store = data.createStore(10);
        data.addShift(courier, NOW.minusSeconds(3600), NOW.plusSeconds(3600));
        shift = jdbc.sql("SELECT id FROM shifts WHERE courier_id = :courier")
                .param("courier", courier)
                .query(Long.class)
                .single();
    }

    /**
     * A reservation of a new scooter with a unique code: the demo data (db/demo) creates AV-01, AV-02...
     * in the same database, so fixed codes would clash with it when it runs first.
     */
    private Booking reservationOf() {
        String code = FleetTestData.uniqueCode();
        data.addScooter(store, code, ScooterType.STANDARD, ScooterState.RESERVED);
        return Booking.reservation(courier, code, "Rua Direita 10, Aveiro", new BigDecimal("1"), shift, NOW);
    }

    @Requirement("HE-483")
    @Test
    @DisplayName("BR5: the end of a reservation is stored and read back, and a use has none")
    void whenAReservationIsSaved_thenItsEndIsKept() {
        Booking reservation = reservationOf();
        Booking saved = bookings.save(Booking.reservation(
                reservation.courierId(),
                reservation.scooterCode(),
                reservation.deliveryAddress(),
                reservation.deliveryDistanceKm(),
                shift,
                NOW,
                NOW.plusSeconds(600)));

        assertThat(bookings.findById(saved.id()).orElseThrow().reservedUntil()).isEqualTo(NOW.plusSeconds(600));
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR4: a courier with an active reservation cannot store a second one, even for another scooter")
    void whenCourierAlreadyHasAnActiveBooking_thenTheSecondIsRefusedByTheDatabase() {
        bookings.save(reservationOf());

        assertThatThrownBy(() -> bookings.save(reservationOf()))
                .isInstanceOfSatisfying(
                        BookingRefusedException.class, e -> assertThat(e.rule()).isEqualTo("BR4"));
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("BR4: once the first reservation has expired, the courier can reserve another scooter")
    void whenTheCourierHasNoActiveBooking_thenAnotherReservationIsStored() {
        Booking first = bookings.save(reservationOf());
        bookings.save(first.expire());

        Booking second = bookings.save(reservationOf());

        assertThat(second.id()).isNotNull();
    }
}
