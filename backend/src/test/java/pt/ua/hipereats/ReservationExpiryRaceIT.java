package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.application.port.in.ReserveScooterCommand;
import pt.ua.hipereats.application.port.in.ReserveScooterUseCase;
import pt.ua.hipereats.application.port.in.StartUseCommand;
import pt.ua.hipereats.application.port.in.StartUseUseCase;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * A courier's request expires their own stale reservation (BR5) while another change of the same scooter
 * is under way (HE-33). While the request waits for the scooter's lock, the reservation is expired and
 * another courier reserves the scooter: that new reservation must stay. Only a real database and its row
 * lock show this, so a test with in-memory ports cannot.
 */
@IntegrationTest
@Requirement("HE-33")
class ReservationExpiryRaceIT {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final String ADDRESS = "Rua Direita 10, Aveiro";
    /** Shorter than the lock timeout of the scooter (3 s). */
    private static final Duration WAIT_FOR_LOCK = Duration.ofSeconds(2);

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestClock clock;

    @Autowired
    private RecordTelemetryUseCase telemetry;

    @Autowired
    private ReserveScooterUseCase reserve;

    @Autowired
    private StartUseUseCase startUse;

    private FleetTestData data;
    private long store;
    private JdbcClient jdbc;
    private String contested;
    private String free;
    private UserAccount courier;
    private UserAccount otherCourier;
    private long staleReservation;

    @BeforeEach
    void setUp() {
        data = new FleetTestData(dataSource);
        jdbc = JdbcClient.create(dataSource);
        clock.setTimeOfToday(LocalTime.of(19, 0));
        long store = data.createStore(10);
        this.store = store;
        contested = FleetTestData.uniqueCode();
        free = FleetTestData.uniqueCode();
        data.addScooter(store, contested, ScooterType.STANDARD, ScooterState.RESERVED);
        data.addScooter(store, free, ScooterType.STANDARD, ScooterState.AVAILABLE);
        telemetry.record(new TelemetryReading(free, OffsetDateTime.now(clock), 80, 40.64, -8.65, true, null));
        courier = courierOnShift(store);
        otherCourier = courierOnShift(store);
        staleReservation = storeReservation(jdbc, courier, at(LocalTime.of(18, 30)));
    }

    @AfterEach
    void realTime() {
        clock.reset();
    }

    private Instant at(LocalTime time) {
        return clock.today().atTime(time).atZone(LISBON).toInstant();
    }

    private UserAccount courierOnShift(long store) {
        UserAccount account = accounts.create("courier-" + UUID.randomUUID() + "@example.test", Role.COURIER, store);
        data.addShift(account.id(), at(LocalTime.of(18, 0)), at(LocalTime.of(22, 0)));
        return account;
    }

    /** Stores a reservation of the contested scooter. */
    private long storeReservation(JdbcClient db, UserAccount account, Instant reservedAt) {
        return db.sql("INSERT INTO bookings (courier_id, scooter_code, status, delivery_address,"
                        + " delivery_distance_km, shift_id, reserved_at)"
                        + " SELECT :courier, :code, 'RESERVED', :address, 1, id, :reserved"
                        + " FROM shifts WHERE courier_id = :courier RETURNING id")
                .param("courier", account.id())
                .param("code", contested)
                .param("address", ADDRESS)
                .param("reserved", Timestamp.from(reservedAt))
                .query(Long.class)
                .single();
    }

    /**
     * Runs the request while another transaction holds the contested scooter. Once the request waits for
     * it, that transaction expires the stale reservation, stores the other courier's, and commits.
     */
    private void whileTheOtherCourierReservesTheScooter(Runnable request) throws Exception {
        CompletableFuture<Void> running;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            JdbcClient other = JdbcClient.create(new SingleConnectionDataSource(connection, true));
            other.sql("SELECT id FROM scooters WHERE code = :code FOR UPDATE")
                    .param("code", contested)
                    .query(Long.class)
                    .single();
            running = CompletableFuture.runAsync(request);
            waitUntilARequestWaitsForALock();
            other.sql("UPDATE bookings SET status = 'EXPIRED' WHERE id = :id")
                    .param("id", staleReservation)
                    .update();
            storeReservation(other, otherCourier, clock.instant());
            connection.commit();
        }
        running.get(10, TimeUnit.SECONDS);
    }

    private void waitUntilARequestWaitsForALock() throws InterruptedException {
        long deadline = System.nanoTime() + WAIT_FOR_LOCK.toNanos();
        while (jdbc.sql("SELECT count(*) FROM pg_stat_activity"
                                + " WHERE datname = current_database() AND wait_event_type = 'Lock'")
                        .query(Long.class)
                        .single()
                == 0) {
            assertThat(System.nanoTime())
                    .as("the request waits for the scooter's lock")
                    .isLessThan(deadline);
            Thread.sleep(20);
        }
    }

    private String statusOfTheOtherCouriersBooking() {
        return jdbc.sql("SELECT status FROM bookings WHERE courier_id = :courier")
                .param("courier", otherCourier.id())
                .query(String.class)
                .single();
    }

    @Test
    @DisplayName("BR5: reserving another scooter does not release the one another courier has just reserved")
    void whenTheStaleReservationExpiredMeanwhile_thenANewReservationLeavesTheOtherCouriersScooterReserved()
            throws Exception {
        whileTheOtherCourierReservesTheScooter(() -> reserve.reserve(
                courier.email(),
                new ReserveScooterCommand(free, data.addOrder(store, ADDRESS, BigDecimal.ONE, clock.instant()))));

        assertThat(data.stateOf(contested)).isEqualTo(ScooterState.RESERVED);
        assertThat(statusOfTheOtherCouriersBooking()).isEqualTo("RESERVED");
        assertThat(data.stateOf(free)).isEqualTo(ScooterState.RESERVED);
    }

    @Test
    @DisplayName("BR5: starting a use of another scooter does not release the one another courier has just reserved")
    void whenTheStaleReservationExpiredMeanwhile_thenANewUseLeavesTheOtherCouriersScooterReserved() throws Exception {
        whileTheOtherCourierReservesTheScooter(() -> startUse.start(
                courier.email(),
                new StartUseCommand(free, data.addOrder(store, ADDRESS, BigDecimal.ONE, clock.instant()))));

        assertThat(data.stateOf(contested)).isEqualTo(ScooterState.RESERVED);
        assertThat(statusOfTheOtherCouriersBooking()).isEqualTo("RESERVED");
        assertThat(data.stateOf(free)).isEqualTo(ScooterState.IN_USE);
    }
}
