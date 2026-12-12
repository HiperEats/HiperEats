package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * Ending a use through the REST API, on the whole application and a real PostgreSQL (HE-34): two
 * requests that end the same use at once. Only the row lock of the database orders them, so a test
 * with in-memory ports cannot show it. Also the deadline stored with the ticket of a use that ends
 * with low battery (HE-200), with the rule values of {@code application.properties}.
 */
@IntegrationTest
class EndUseIT {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final double LATITUDE = 40.6405;
    private static final double LONGITUDE = -8.6538;
    /** A single race may happen to run one request after the other: it is repeated. */
    private static final int ROUNDS = 5;

    @Autowired
    private RestTestClient client;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestClock clock;

    @Autowired
    private RecordTelemetryUseCase telemetry;

    private FleetTestData data;
    private JdbcClient jdbc;
    private long store;
    private UserAccount courier;
    private String token;
    private long shiftId;

    @BeforeEach
    void setUp() {
        data = new FleetTestData(dataSource);
        jdbc = JdbcClient.create(dataSource);
        store = data.createStore(10);
        jdbc.sql("UPDATE stores SET latitude = :latitude, longitude = :longitude WHERE id = :id")
                .param("latitude", LATITUDE)
                .param("longitude", LONGITUDE)
                .param("id", store)
                .update();
        clock.setTimeOfToday(LocalTime.NOON);
        String email = "courier-" + UUID.randomUUID() + "@example.test";
        courier = accounts.create(email, Role.COURIER, store);
        token = accounts.tokenOf(email, TestAccounts.PASSWORD);
        data.addShift(courier.id(), at(LocalTime.of(6, 0)), at(LocalTime.of(23, 0)));
        shiftId = jdbc.sql("SELECT id FROM shifts WHERE courier_id = :courier")
                .param("courier", courier.id())
                .query(Long.class)
                .single();
    }

    @AfterEach
    void realTime() {
        clock.reset();
    }

    private Instant at(LocalTime time) {
        return clock.today().atTime(time).atZone(LISBON).toInstant();
    }

    /** A use started at 11:30 of a scooter that has just reported that it is locked at the store. */
    private long useOfALockedScooter() {
        return useOfALockedScooter(60);
    }

    private long useOfALockedScooter(int battery) {
        String code = FleetTestData.uniqueCode();
        data.addScooter(store, code, ScooterType.STANDARD, ScooterState.IN_USE);
        telemetry.record(new TelemetryReading(
                code, clock.instant().atOffset(ZoneOffset.UTC), battery, LATITUDE, LONGITUDE, true, null));
        return jdbc.sql("INSERT INTO bookings (courier_id, scooter_code, status, delivery_address,"
                        + " delivery_distance_km, shift_id, started_at)"
                        + " VALUES (:courier, :code, 'IN_USE', 'Rua Direita 10, Aveiro', 1, :shift, :started)"
                        + " RETURNING id")
                .param("courier", courier.id())
                .param("code", code)
                .param("shift", shiftId)
                .param("started", Timestamp.from(at(LocalTime.of(11, 30))))
                .query(Long.class)
                .single();
    }

    private int end(CountDownLatch go, long useId) throws InterruptedException {
        go.await();
        return end(useId);
    }

    private int end(long useId) {
        return client.patch()
                .uri("/api/v1/bookings/{id}", useId)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("status", "ENDED"))
                .exchange()
                .returnResult(String.class)
                .getStatus()
                .value();
    }

    @Test
    @Requirement("HE-34")
    void whenTheCourierEndsTheSameUseTwiceAtOnce_thenOneEndsItAndTheOtherFindsNoUseInProgress() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < ROUNDS; round++) {
                long useId = useOfALockedScooter();
                CountDownLatch go = new CountDownLatch(1);
                List<Future<Integer>> requests = new ArrayList<>();
                requests.add(pool.submit(() -> end(go, useId)));
                requests.add(pool.submit(() -> end(go, useId)));
                go.countDown();
                List<Integer> statuses = new ArrayList<>();
                for (Future<Integer> request : requests) {
                    statuses.add(request.get());
                }

                assertThat(statuses).containsExactlyInAnyOrder(200, 404);
                assertThat(jdbc.sql("SELECT status FROM bookings WHERE id = :id")
                                .param("id", useId)
                                .query(String.class)
                                .single())
                        .isEqualTo("ENDED");
            }
        } finally {
            pool.shutdown();
        }
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: the ticket of a use that ends off-peak with low battery is stored with its deadline")
    void whenAUseEndsOffPeakWithLowBattery_thenTheStoredTicketIsDueTwoHoursAfterTheNextPeakStarts() {
        clock.setTimeOfToday(LocalTime.of(14, 30));
        long useId = useOfALockedScooter(15);

        int status = end(useId);

        assertThat(status).isEqualTo(200);
        assertThat(jdbc.sql("SELECT due_at FROM maintenance_tickets WHERE booking_id = :use")
                        .param("use", useId)
                        .query(Instant.class)
                        .single())
                .isEqualTo(at(LocalTime.of(21, 0)));
    }
}
