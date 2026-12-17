package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * SLO3 (HE-862): 50 couriers ask for the same scooter at once, through the REST API and on a real
 * PostgreSQL. The k6 test of {@code load-tests/other-slos.js} checks the same on a deployed stack.
 */
@IntegrationTest
class DoubleBookingIT {

    private static final int COURIERS = 50;
    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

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

    @Autowired
    private RecordingScooterCommandSender commands;

    private FleetTestData data;
    private String scooter;
    private List<String> tokens;
    private List<Long> orders;

    @BeforeEach
    void setUp() {
        data = new FleetTestData(dataSource);
        clock.setTimeOfToday(LocalTime.NOON);
        long store = data.createStore(1);
        scooter = FleetTestData.uniqueCode();
        data.addScooter(store, scooter, ScooterType.STANDARD, ScooterState.AVAILABLE);
        telemetry.record(new TelemetryReading(
                scooter, clock.instant().atOffset(ZoneOffset.UTC), 100, 40.6405, -8.6538, true, null));
        tokens = new ArrayList<>();
        orders = new ArrayList<>();
        for (int i = 0; i < COURIERS; i++) {
            tokens.add(courierOnShift(store));
            // Each courier their own order (HE-215), so that only the scooter is disputed.
            orders.add(data.addOrder(store, "Rua Direita 10, Aveiro", new BigDecimal("1.5"), clock.instant()));
        }
    }

    @AfterEach
    void realTime() {
        clock.reset();
    }

    /** A new courier of the store, on shift now (BR3); returns their access token. */
    private String courierOnShift(long store) {
        String email = "courier-" + UUID.randomUUID() + "@example.test";
        long id = accounts.create(email, Role.COURIER, store).id();
        data.addShift(
                id,
                clock.today().atTime(6, 0).atZone(LISBON).toInstant(),
                clock.today().atTime(23, 0).atZone(LISBON).toInstant());
        return accounts.tokenOf(email, TestAccounts.PASSWORD);
    }

    private int startUse(String token, long order) {
        return client.post()
                .uri("/api/v1/bookings")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("scooterCode", scooter, "orderId", order))
                .exchange()
                .returnResult(String.class)
                .getStatus()
                .value();
    }

    @Test
    @Requirement("HE-32")
    @DisplayName("SLO3: of 50 concurrent requests for the same scooter, 1 is accepted and 49 are refused with 409")
    void when50CouriersStartAUseOfTheSameScooterAtOnce_thenOneStartsItAndTheOthersGetAConflict() throws Exception {
        CyclicBarrier allReady = new CyclicBarrier(COURIERS);
        ExecutorService pool = Executors.newFixedThreadPool(COURIERS);
        List<Integer> statuses = new ArrayList<>();
        try {
            List<Future<Integer>> requests = new ArrayList<>();
            for (int i = 0; i < COURIERS; i++) {
                String token = tokens.get(i);
                long order = orders.get(i);
                requests.add(pool.submit(() -> {
                    allReady.await(30, TimeUnit.SECONDS);
                    return startUse(token, order);
                }));
            }
            for (Future<Integer> request : requests) {
                statuses.add(request.get(60, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }

        List<Integer> expected = new ArrayList<>(Collections.nCopies(COURIERS - 1, 409));
        expected.add(201);
        assertThat(statuses).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(JdbcClient.create(dataSource)
                        .sql("SELECT count(*) FROM bookings WHERE scooter_code = :code")
                        .param("code", scooter)
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);
        assertThat(commands.unlocked()).containsOnlyOnce(scooter);
    }
}
