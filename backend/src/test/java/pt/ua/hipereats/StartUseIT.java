package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

/** Starting a use through the REST API, on the whole application and a real PostgreSQL (HE-32). */
@IntegrationTest
@Requirement("HE-32")
class StartUseIT {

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
    private JdbcClient jdbc;
    private String code;
    private UserAccount courier;

    @BeforeEach
    void setUp() {
        data = new FleetTestData(dataSource);
        jdbc = JdbcClient.create(dataSource);
        long store = data.createStore(10);
        code = FleetTestData.uniqueCode();
        data.addScooter(store, code, ScooterType.STANDARD, ScooterState.AVAILABLE);
        clock.setTimeOfToday(LocalTime.of(19, 40));
        telemetry.record(new TelemetryReading(code, OffsetDateTime.now(clock), 80, 40.64, -8.65, true, null));
        courier = accounts.create("courier-" + UUID.randomUUID() + "@example.test", Role.COURIER, store);
        data.addShift(
                courier.id(),
                clock.today().atTime(18, 0).atZone(LISBON).toInstant(),
                clock.today().atTime(22, 0).atZone(LISBON).toInstant());
    }

    @AfterEach
    void realTime() {
        clock.reset();
    }

    private Map<String, Object> body(String code) {
        // HE-215: the delivery is an order of the generator for the scooter's store, 1.5 km away.
        return Map.of(
                "scooterCode", code, "orderId", data.addOrderFor(code, null, new BigDecimal("1.5"), Instant.now()));
    }

    @Test
    void whenNoToken_then401AndTheScooterStaysAvailable() {
        client.post()
                .uri("/api/v1/bookings")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body(code))
                .exchange()
                .expectStatus()
                .isUnauthorized();

        assertThat(data.stateOf(code)).isEqualTo(ScooterState.AVAILABLE);
    }

    @Test
    void whenCourierStartsAUse_thenTheUseIsStoredWithItsDeliveryAndShiftAndTheScooterIsUnlocked() {
        String token = "Bearer " + accounts.tokenOf(courier);
        var created = client.post()
                .uri("/api/v1/bookings")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body(code))
                .exchange()
                .expectStatus()
                .isCreated()
                .expectHeader()
                .exists("Location")
                .returnResult(String.class);
        assertThat(created.getResponseBody()).contains("\"status\":\"IN_USE\"", code);

        // The Location is the use itself, readable by its courier.
        client.get()
                .uri(created.getResponseHeaders().getLocation())
                .header("Authorization", token)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.scooterCode")
                .isEqualTo(code);

        Map<String, Object> stored = jdbc.sql(
                        "SELECT b.status, b.delivery_address, b.delivery_distance_km,"
                                + " s.starts_at FROM bookings b JOIN shifts s ON s.id = b.shift_id WHERE b.scooter_code = :code")
                .param("code", code)
                .query()
                .singleRow();
        assertThat(stored.get("status")).isEqualTo("IN_USE");
        assertThat(stored.get("delivery_address")).isEqualTo("Rua Direita 10, Aveiro");
        assertThat(stored.get("delivery_distance_km").toString()).isEqualTo("1.50");
        assertThat(data.stateOf(code)).isEqualTo(ScooterState.IN_USE);
        assertThat(commands.unlocked()).contains(code);
    }
}
