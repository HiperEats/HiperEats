package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.application.port.out.UseDistanceRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/**
 * The courier dashboard on the whole application and a real PostgreSQL (HE-39): the courier's uses
 * through {@code GET /api/v1/bookings}, their shape and order, and who may read them. No endpoint
 * creates uses, so they are loaded as data, each with its shift (BR3); the distance goes through the
 * port that telemetry fills (HE-198).
 */
@IntegrationTest
class CourierDashboardIT {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final String BOOKINGS = "/api/v1/bookings";
    private static final ParameterizedTypeReference<List<Map<String, Object>>> USES =
            new ParameterizedTypeReference<>() {};

    @Autowired
    private RestTestClient client;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestClock clock;

    @Autowired
    private UseDistanceRepository distances;

    private FleetTestData data;
    private JdbcClient jdbc;
    private String storeName;
    private long store;
    private long courier;
    private long shift;
    private String token;

    @BeforeEach
    void setUp() {
        data = new FleetTestData(dataSource);
        jdbc = JdbcClient.create(dataSource);
        clock.setTimeOfToday(LocalTime.NOON);
        storeName = "Aveiro " + FleetTestData.uniqueCode();
        store = data.createStore(storeName, 10);
        String email = "courier-" + UUID.randomUUID() + "@example.test";
        courier = accounts.create(email, Role.COURIER, store).id();
        token = accounts.tokenOf(email, TestAccounts.PASSWORD);
        shift = shiftOf(courier);
    }

    @AfterEach
    void realTime() {
        clock.reset();
    }

    private Instant at(String time) {
        return clock.today().atTime(LocalTime.parse(time)).atZone(LISBON).toInstant();
    }

    /** A shift from 06:00 to 23:00 today, in which every use of the tests starts (BR3); returns its id. */
    private long shiftOf(long courierId) {
        data.addShift(courierId, at("06:00"), at("23:00"));
        return jdbc.sql("SELECT id FROM shifts WHERE courier_id = :courier")
                .param("courier", courierId)
                .query(Long.class)
                .single();
    }

    private long endedUse(long courierId, long shiftId, String startedAt, String endedAt, String overtimeCharge) {
        return insertBooking(
                courierId, shiftId, "ENDED", null, at(startedAt), at(endedAt), new BigDecimal(overtimeCharge));
    }

    private long useInProgress(long courierId, long shiftId, String startedAt) {
        return insertBooking(courierId, shiftId, "IN_USE", null, at(startedAt), null, null);
    }

    private long reservation(long courierId, long shiftId) {
        return insertBooking(courierId, shiftId, "RESERVED", clock.instant(), null, null, null);
    }

    /** A booking on a new scooter of the store, in the state its status needs; returns the booking's id. */
    private long insertBooking(
            long courierId,
            long shiftId,
            String status,
            Instant reservedAt,
            Instant startedAt,
            Instant endedAt,
            BigDecimal overtimeCharge) {
        ScooterState state = switch (status) {
            case "IN_USE" -> ScooterState.IN_USE;
            case "RESERVED" -> ScooterState.RESERVED;
            default -> ScooterState.AVAILABLE;
        };
        String code = FleetTestData.uniqueCode();
        data.addScooter(store, code, ScooterType.STANDARD, state);
        return jdbc.sql("INSERT INTO bookings (courier_id, scooter_code, status, delivery_address,"
                        + " delivery_distance_km, shift_id, reserved_at, started_at, ended_at, overtime_charge)"
                        + " VALUES (:courier, :code, :status, 'Rua Direita 10, Aveiro', 1, :shift, :reserved,"
                        + " :started, :ended, :charge) RETURNING id")
                .param("courier", courierId)
                .param("code", code)
                .param("status", status)
                .param("shift", shiftId)
                .param("reserved", reservedAt == null ? null : Timestamp.from(reservedAt))
                .param("started", startedAt == null ? null : Timestamp.from(startedAt))
                .param("ended", endedAt == null ? null : Timestamp.from(endedAt))
                .param("charge", overtimeCharge)
                .query(Long.class)
                .single();
    }

    private List<Map<String, Object>> dashboardOf(String userToken) {
        return client.get()
                .uri(BOOKINGS)
                .header("Authorization", "Bearer " + userToken)
                .exchange()
                .expectStatus()
                .isOk()
                .returnResult(USES)
                .getResponseBody();
    }

    private static List<Long> idsOf(List<Map<String, Object>> uses) {
        return uses.stream().map(use -> ((Number) use.get("id")).longValue()).toList();
    }

    @Test
    @Requirement("HE-39")
    @DisplayName("BR7, BR10: an ended use shows its duration, its distance in km and the overtime charged to the chain")
    void whenCourierHasAnEndedUseWithOvertime_thenTheUseShowsItsFields() {
        long use = endedUse(courier, shift, "10:00", "10:40", "2.00");
        distances.add(use, new BigDecimal("12.5"));

        List<Map<String, Object>> uses = dashboardOf(token);

        assertThat(uses).singleElement().satisfies(shown -> {
            assertThat(((Number) shown.get("id")).longValue()).isEqualTo(use);
            assertThat(shown.get("scooterCode")).isInstanceOf(String.class);
            assertThat((String) shown.get("scooterCode")).isNotBlank();
            assertThat(shown.get("storeName")).isEqualTo(storeName);
            assertThat(Instant.parse(shown.get("startedAt").toString())).isEqualTo(at("10:00"));
            assertThat(Instant.parse(shown.get("endedAt").toString())).isEqualTo(at("10:40"));
            assertThat(shown.get("state")).isEqualTo("ENDED");
            assertThat(((Number) shown.get("durationMinutes")).longValue()).isEqualTo(40);
            assertThat(new BigDecimal(shown.get("distanceKm").toString())).isEqualByComparingTo("12.5");
            assertThat(new BigDecimal(shown.get("overtimeCharge").toString())).isEqualByComparingTo("2");
        });
    }

    @Test
    @Requirement("HE-39")
    void whenUseIsInProgress_thenItsDurationIsCountedToNowAndItsDistanceAndOvertimeAreNull() {
        useInProgress(courier, shift, "11:30");

        List<Map<String, Object>> uses = dashboardOf(token);

        assertThat(uses).singleElement().satisfies(shown -> {
            assertThat(shown.get("state")).isEqualTo("IN_PROGRESS");
            assertThat(shown.get("endedAt")).isNull();
            assertThat(((Number) shown.get("durationMinutes")).longValue()).isEqualTo(30);
            assertThat(shown).containsKeys("distanceKm", "overtimeCharge");
            assertThat(shown.get("distanceKm")).isNull();
            assertThat(shown.get("overtimeCharge")).isNull();
        });
    }

    @Test
    @Requirement("HE-39")
    void whenCourierHasUsesInProgressAndEnded_thenTheOneInProgressComesFirstThenTheNewestFirst() {
        long oldest = endedUse(courier, shift, "08:00", "08:30", "0.00");
        long newer = endedUse(courier, shift, "09:00", "09:20", "0.00");
        long active = useInProgress(courier, shift, "11:30");

        assertThat(idsOf(dashboardOf(token))).containsExactly(active, newer, oldest);
    }

    @Test
    @Requirement("HE-39")
    void whenCourierHasNoUses_thenTheListIsEmpty() {
        assertThat(dashboardOf(token)).isEmpty();
    }

    @Test
    @Requirement("HE-39")
    void whenCourierHasOnlyAReservation_thenNoUseIsListed() {
        reservation(courier, shift);

        assertThat(dashboardOf(token)).isEmpty();
    }

    @Test
    @Requirement("HE-39")
    void whenAnotherCourierHasAUse_thenItIsNotListed() {
        long mine = endedUse(courier, shift, "10:00", "10:40", "0.00");
        String otherEmail = "courier-" + UUID.randomUUID() + "@example.test";
        long other = accounts.create(otherEmail, Role.COURIER, store).id();
        useInProgress(other, shiftOf(other), "11:30");

        assertThat(idsOf(dashboardOf(token))).containsExactly(mine);
    }

    @Test
    @Requirement("HE-39")
    void whenNoTokenIsSent_thenTheRequestIsUnauthorized() {
        client.get().uri(BOOKINGS).exchange().expectStatus().isUnauthorized();
    }

    @ParameterizedTest(name = "{0} is not a courier")
    @EnumSource(value = Role.class, names = "COURIER", mode = EnumSource.Mode.EXCLUDE)
    @Requirement("HE-39")
    void whenTheUserIsNotACourier_thenTheRequestIsForbidden(Role role) {
        String email = role.name().toLowerCase(Locale.ROOT) + "-" + UUID.randomUUID() + "@example.test";
        if (role.belongsToStore()) {
            accounts.create(email, role, store);
        } else {
            accounts.create(email, role);
        }
        String userToken = accounts.tokenOf(email, TestAccounts.PASSWORD);

        int status = client.get()
                .uri(BOOKINGS)
                .header("Authorization", "Bearer " + userToken)
                .exchange()
                .returnResult(String.class)
                .getStatus()
                .value();

        assertThat(status).as("status of the dashboard for a %s", role).isEqualTo(403);
    }
}
