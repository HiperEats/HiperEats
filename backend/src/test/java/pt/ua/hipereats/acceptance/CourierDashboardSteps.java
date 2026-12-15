package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.TestAccounts;
import pt.ua.hipereats.TestClock;
import pt.ua.hipereats.application.port.out.UseDistanceRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.booking.OvertimeRule;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/**
 * Steps of {@code HE-39_courier_dashboard.feature}: the uses of the courier, in progress and past, as
 * the dashboard lists them (HE-39, BR7, BR10). The uses are loaded as data, with their shifts (no
 * endpoint creates them, HE-214); the distance goes through the port that HE-198 fills, and the
 * overtime charge is the one {@code EndUseService} stores at the end of a use (BR7). The courier
 * lists them through the REST API.
 */
public class CourierDashboardSteps {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final ParameterizedTypeReference<List<Map<String, Object>>> USES =
            new ParameterizedTypeReference<>() {};
    private static final Pattern QUOTED = Pattern.compile("\"([^\"]+)\"");
    /** Start of the use of another courier: it is not on the dashboard of the logged-in courier. */
    private static final String OTHER_COURIERS_USE_START = "2026-11-23 19:00";

    private final RestTestClient client;
    private final AccountSteps accounts;
    private final SeeAvailableScootersSteps fleet;
    private final TestAccounts testAccounts;
    private final TestClock clock;
    private final UseDistanceRepository distances;
    private final OvertimeRule overtimeRule;
    private final FleetTestData data;
    private final JdbcClient jdbc;

    /** The uses the courier listed last, as the API answered them. */
    private List<Map<String, Object>> dashboard;

    public CourierDashboardSteps(
            RestTestClient client,
            AccountSteps accounts,
            SeeAvailableScootersSteps fleet,
            TestAccounts testAccounts,
            TestClock clock,
            UseDistanceRepository distances,
            OvertimeRule overtimeRule,
            DataSource dataSource) {
        this.client = client;
        this.accounts = accounts;
        this.fleet = fleet;
        this.testAccounts = testAccounts;
        this.clock = clock;
        this.distances = distances;
        this.overtimeRule = overtimeRule;
        this.data = new FleetTestData(dataSource);
        this.jdbc = JdbcClient.create(dataSource);
    }

    @Given("the courier has these uses")
    public void theCourierHasTheseUses(DataTable table) {
        long courier = idOf(accounts.loggedInEmail());
        long store = currentStore();
        for (Map<String, String> row : table.asMaps()) {
            String code = fleet.code(row.get("scooter"));
            Instant startedAt = atLisbon(row.get("started"));
            String endedAt = row.get("ended");
            if (endedAt == null || endedAt.isBlank()) {
                data.addScooter(store, code, ScooterType.STANDARD, ScooterState.IN_USE);
                insertUse(courier, code, "IN_USE", shiftAround(courier, startedAt), startedAt, null, null);
            } else {
                data.addScooter(store, code, ScooterType.STANDARD, ScooterState.AVAILABLE);
                insertUse(
                        courier,
                        code,
                        "ENDED",
                        shiftAround(courier, startedAt),
                        startedAt,
                        atLisbon(endedAt),
                        BigDecimal.ZERO);
            }
        }
    }

    @Given("another courier has a use of scooter {string}")
    public void anotherCourierHasAUseOfScooter(String featureCode) {
        String email = "courier-" + UUID.randomUUID() + "@example.test";
        long store = currentStore();
        testAccounts.create(email, Role.COURIER, store);
        long courier = idOf(email);
        String code = fleet.code(featureCode);
        data.addScooter(store, code, ScooterType.STANDARD, ScooterState.IN_USE);
        Instant startedAt = atLisbon(OTHER_COURIERS_USE_START);
        insertUse(courier, code, "IN_USE", shiftAround(courier, startedAt), startedAt, null, null);
    }

    /**
     * BR7 and BR10: yesterday the use started at 10:00 and lasted {@code minutes}; its shift ended
     * {@code minutesAfterShift} minutes before the use ended. The overtime charge is the one the rule
     * gives for that overtime, as the use stores it when it ends.
     */
    @Given(
            "the courier has a past use of {int} min and {bigdecimal} km that ended {int} minutes after the end of their shift")
    public void theCourierHasAPastUse(int minutes, BigDecimal kilometres, int minutesAfterShift) {
        long courier = idOf(accounts.loggedInEmail());
        String code = data.addScooter(currentStore(), ScooterState.AVAILABLE);
        Instant startedAt =
                clock.today().minusDays(1).atTime(10, 0).atZone(LISBON).toInstant();
        Instant endedAt = startedAt.plus(Duration.ofMinutes(minutes));
        Instant shiftEndsAt = endedAt.minus(Duration.ofMinutes(minutesAfterShift));
        long shift = insertShift(courier, startedAt.minus(Duration.ofHours(1)), shiftEndsAt);
        BigDecimal charge = overtimeRule.charge(overtimeRule.overtime(startedAt, shiftEndsAt, endedAt));
        long use = insertUse(courier, code, "ENDED", shift, startedAt, endedAt, charge);
        distances.add(use, kilometres);
    }

    @Given("the courier has no uses")
    public void theCourierHasNoUses() {
        long courier = idOf(accounts.loggedInEmail());
        assertThat(jdbc.sql("SELECT count(*) FROM bookings WHERE courier_id = :courier")
                        .param("courier", courier)
                        .query(Long.class)
                        .single())
                .isZero();
    }

    @When("the courier opens the dashboard")
    public void theCourierOpensTheDashboard() {
        dashboard = open(accounts.accessToken())
                .expectStatus()
                .isOk()
                .returnResult(USES)
                .getResponseBody();
    }

    @When("the user opens the courier dashboard")
    public void theUserOpensTheCourierDashboard() {
        accounts.lastResponse(open(accounts.accessToken()));
    }

    @Then("^the dashboard lists the uses of (.+) in this order$")
    public void theDashboardListsTheUsesInThisOrder(String featureCodes) {
        List<String> expected = QUOTED.matcher(featureCodes)
                .results()
                .map(match -> fleet.code(match.group(1)))
                .toList();
        assertThat(scooterCodes()).containsExactlyElementsOf(expected);
    }

    @Then("the dashboard does not list the use of {string}")
    public void theDashboardDoesNotListTheUseOf(String featureCode) {
        assertThat(scooterCodes()).doesNotContain(fleet.code(featureCode));
    }

    @Then("the dashboard lists no uses")
    public void theDashboardListsNoUses() {
        assertThat(dashboard).isEmpty();
    }

    @Then(
            "the use shows a duration of {int} min, a distance of {bigdecimal} km and an overtime charge of € {int} to the chain")
    public void theUseShowsItsDurationDistanceAndOvertime(int minutes, BigDecimal kilometres, int euros) {
        assertThat(dashboard).singleElement().satisfies(use -> {
            assertThat(use.get("state")).isEqualTo("ENDED");
            assertThat(((Number) use.get("durationMinutes")).longValue()).isEqualTo(minutes);
            assertThat(new BigDecimal(use.get("distanceKm").toString())).isEqualByComparingTo(kilometres);
            assertThat(new BigDecimal(use.get("overtimeCharge").toString()))
                    .isEqualByComparingTo(BigDecimal.valueOf(euros));
        });
    }

    private ResponseSpec open(String token) {
        return client.get()
                .uri("/api/v1/bookings")
                .header("Authorization", "Bearer " + token)
                .exchange();
    }

    private List<String> scooterCodes() {
        return dashboard.stream().map(use -> (String) use.get("scooterCode")).toList();
    }

    private long currentStore() {
        return fleet.store(fleet.courierStoreName());
    }

    private static Instant atLisbon(String dateTime) {
        return LocalDateTime.parse(dateTime, WHEN).atZone(LISBON).toInstant();
    }

    private long idOf(String email) {
        return jdbc.sql("SELECT id FROM user_accounts WHERE email = :email")
                .param("email", email)
                .query(Long.class)
                .single();
    }

    /** A shift that starts an hour before the use and lasts five hours: the use starts in it (BR3). */
    private long shiftAround(long courier, Instant startedAt) {
        return insertShift(courier, startedAt.minus(Duration.ofHours(1)), startedAt.plus(Duration.ofHours(5)));
    }

    private long insertShift(long courier, Instant startsAt, Instant endsAt) {
        data.addShift(courier, startsAt, endsAt);
        return jdbc.sql("SELECT id FROM shifts WHERE courier_id = :courier AND starts_at = :start")
                .param("courier", courier)
                .param("start", Timestamp.from(startsAt))
                .query(Long.class)
                .single();
    }

    private long insertUse(
            long courier,
            String code,
            String status,
            long shift,
            Instant startedAt,
            Instant endedAt,
            BigDecimal charge) {
        return jdbc.sql("INSERT INTO bookings (courier_id, scooter_code, status, delivery_address,"
                        + " delivery_distance_km, shift_id, started_at, ended_at, overtime_charge)"
                        + " VALUES (:courier, :code, :status, 'Rua Direita 10, Aveiro', 1, :shift, :started, :ended,"
                        + " :charge) RETURNING id")
                .param("courier", courier)
                .param("code", code)
                .param("status", status)
                .param("shift", shift)
                .param("started", Timestamp.from(startedAt))
                .param("ended", endedAt == null ? null : Timestamp.from(endedAt))
                .param("charge", charge)
                .query(Long.class)
                .single();
    }
}
