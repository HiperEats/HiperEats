package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import pt.ua.hipereats.application.port.in.CancelReservationUseCase;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.ReservationNoLongerActiveException;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/**
 * Cancelling a reservation on the whole application and a real PostgreSQL (HE-38, BR5). The test holds the
 * scooter lock in its own transaction, so the cancel waits for it, and meanwhile the reservation is cancelled
 * and the scooter reserved again by another courier. The waiting cancel must read the reservation after it
 * gets the lock: an in-memory port cannot show that.
 */
@IntegrationTest
class CancelReservationIT {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final Duration WAIT = Duration.ofSeconds(10);

    @Autowired
    private CancelReservationUseCase cancellation;

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestClock clock;

    private FleetTestData data;
    private JdbcClient jdbc;
    private long store;
    private String courierEmail;
    private long courierId;
    private long otherCourierId;
    private long otherShiftId;

    @BeforeEach
    void setUp() {
        data = new FleetTestData(dataSource);
        jdbc = JdbcClient.create(dataSource);
        store = data.createStore(10);
        clock.setTimeOfToday(LocalTime.NOON);
        courierEmail = "courier-" + UUID.randomUUID() + "@example.test";
        courierId = accounts.create(courierEmail, Role.COURIER, store).id();
        data.addShift(courierId, at(LocalTime.of(6, 0)), at(LocalTime.of(23, 0)));
        String otherEmail = "courier-" + UUID.randomUUID() + "@example.test";
        otherCourierId = accounts.create(otherEmail, Role.COURIER, store).id();
        data.addShift(otherCourierId, at(LocalTime.of(6, 0)), at(LocalTime.of(23, 0)));
        otherShiftId = shiftOf(otherCourierId);
    }

    @AfterEach
    void realTime() {
        clock.reset();
    }

    private Instant at(LocalTime time) {
        return clock.today().atTime(time).atZone(LISBON).toInstant();
    }

    private long shiftOf(long courier) {
        return jdbc.sql("SELECT id FROM shifts WHERE courier_id = :courier")
                .param("courier", courier)
                .query(Long.class)
                .single();
    }

    private boolean aRequestWaitsForALock() {
        return jdbc.sql("SELECT count(*) FROM pg_stat_activity"
                                + " WHERE datname = current_database() AND wait_event_type = 'Lock'")
                        .query(Long.class)
                        .single()
                > 0;
    }

    @Requirement("HE-38")
    @Test
    @DisplayName(
            "BR5: a cancel that waits for its scooter does not free a scooter that another courier reserved meanwhile")
    void whenTheReservationIsCancelledWhileAnotherCancelWaitsForTheScooter_thenTheWaitingCancelIsRefused()
            throws Exception {
        String code = FleetTestData.uniqueCode();
        data.addScooter(store, code, ScooterType.STANDARD, ScooterState.RESERVED);
        long reservation = bookings.save(Booking.reservation(
                        courierId,
                        code,
                        "Rua Direita 10, Aveiro",
                        new BigDecimal("1"),
                        shiftOf(courierId),
                        clock.instant()))
                .id();
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            lockScooter(holder, code);
            Future<Booking> waitingCancel = pool.submit(() -> cancellation.cancel(courierEmail, reservation));
            await().atMost(WAIT).until(this::aRequestWaitsForALock);

            // Committed while the cancel waits: the first cancel of the reservation, then the scooter
            // reserved by another courier.
            execute(holder, "UPDATE bookings SET status = 'CANCELLED' WHERE id = ?", reservation);
            execute(
                    holder,
                    "INSERT INTO bookings (courier_id, scooter_code, status, delivery_address,"
                            + " delivery_distance_km, shift_id, reserved_at)"
                            + " VALUES (?, ?, 'RESERVED', 'Rua do Carmo 2, Aveiro', 1, ?, ?)",
                    otherCourierId,
                    code,
                    otherShiftId,
                    Timestamp.from(clock.instant()));
            holder.commit();

            assertThatThrownBy(() -> waitingCancel.get(WAIT.toSeconds(), TimeUnit.SECONDS))
                    .hasCauseInstanceOf(ReservationNoLongerActiveException.class);
            assertThat(jdbc.sql("SELECT state FROM scooters WHERE code = :code")
                            .param("code", code)
                            .query(String.class)
                            .single())
                    .isEqualTo("RESERVED");
        } finally {
            pool.shutdownNow();
        }
    }

    private static void lockScooter(Connection connection, String code) throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement("SELECT code FROM scooters WHERE code = ? FOR UPDATE")) {
            statement.setString(1, code);
            try (ResultSet ignored = statement.executeQuery()) {
                assertThat(ignored.next()).isTrue();
            }
        }
    }

    private static void execute(Connection connection, String sql, Object... params) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                statement.setObject(i + 1, params[i]);
            }
            statement.executeUpdate();
        }
    }
}
