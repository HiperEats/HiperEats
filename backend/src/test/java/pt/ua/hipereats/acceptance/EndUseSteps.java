package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.Before;
import io.cucumber.java.Scenario;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.TestAccounts;
import pt.ua.hipereats.TestClock;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.LowBatteryRule;
import pt.ua.hipereats.domain.fleet.Positions;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * Steps of {@code HE-34_end_use.feature}. The stores and scooters are those of {@link
 * SeeAvailableScootersSteps} (names local to the scenario), placed at the positions of the demo
 * stores; the use and its shift are loaded as data, the scooter reports through the telemetry use
 * case, as the simulator would, and the use is ended through the REST API.
 *
 * <p>The clock is fixed at noon, so that the overtime of a use does not grow while the scenario runs.
 */
public class EndUseSteps {

    private static final LocalTime NOON = LocalTime.NOON;

    /** The positions of the stores the feature names (those of the demo stores and the simulator). */
    private static final Map<String, GeoPosition> POSITIONS = Map.of(
            "Aveiro", new GeoPosition(40.6405, -8.6538),
            "Ílhavo", new GeoPosition(40.6005, -8.6669),
            "Águeda", new GeoPosition(40.5747, -8.4483));

    private final RestTestClient client;
    private final SeeAvailableScootersSteps fleet;
    private final AccountSteps accounts;
    private final TestAccounts testAccounts;
    private final TestClock clock;
    private final RecordTelemetryUseCase telemetry;
    private final LowBatteryRule lowBattery;
    private final FleetTestData data;
    private final JdbcClient jdbc;

    /** The background's use. */
    private long useId;
    /** Each reading is a second newer than the one before, so that none is ignored as stale. */
    private int readings;

    private ResponseSpec response;
    private String otherCourierToken;
    private long otherCourierEndedUseId;

    public EndUseSteps(
            RestTestClient client,
            SeeAvailableScootersSteps fleet,
            AccountSteps accounts,
            TestAccounts testAccounts,
            TestClock clock,
            RecordTelemetryUseCase telemetry,
            LowBatteryRule lowBattery,
            DataSource dataSource) {
        this.client = client;
        this.fleet = fleet;
        this.accounts = accounts;
        this.testAccounts = testAccounts;
        this.clock = clock;
        this.telemetry = telemetry;
        this.lowBattery = lowBattery;
        this.data = new FleetTestData(dataSource);
        this.jdbc = JdbcClient.create(dataSource);
    }

    /** The store of the scenario with this name, at the position of the store of that name. */
    private long locatedStore(String name) {
        long id = fleet.store(name);
        GeoPosition position = POSITIONS.get(name);
        jdbc.sql("UPDATE stores SET latitude = :latitude, longitude = :longitude WHERE id = :id")
                .param("latitude", position.latitude())
                .param("longitude", position.longitude())
                .param("id", id)
                .update();
        return id;
    }

    private Instant at(LocalTime time) {
        return clock.today().atTime(time).atZone(clock.getZone()).toInstant();
    }

    private long idOf(String email) {
        return jdbc.sql("SELECT id FROM user_accounts WHERE email = :email")
                .param("email", email)
                .query(Long.class)
                .single();
    }

    /** A shift from 06:00 to 23:00, so that no use of the feature runs past it. */
    private long shiftOf(long courierId) {
        data.addShift(courierId, at(LocalTime.of(6, 0)), at(LocalTime.of(23, 0)));
        return jdbc.sql("SELECT id FROM shifts WHERE courier_id = :courier ORDER BY id DESC LIMIT 1")
                .param("courier", courierId)
                .query(Long.class)
                .single();
    }

    private long putBooking(long courierId, String code, String status, Instant startedAt, Instant endedAt) {
        return jdbc.sql("INSERT INTO bookings (courier_id, scooter_code, status, delivery_address,"
                        + " delivery_distance_km, shift_id, started_at, ended_at, overtime_charge)"
                        + " VALUES (:courier, :code, :status, 'Rua Direita 10, Aveiro', 1, :shift, :started, :ended,"
                        + " :charge) RETURNING id")
                .param("courier", courierId)
                .param("code", code)
                .param("status", status)
                .param("shift", shiftOf(courierId))
                .param("started", Timestamp.from(startedAt))
                .param("ended", endedAt == null ? null : Timestamp.from(endedAt))
                .param("charge", endedAt == null ? null : BigDecimal.ZERO)
                .query(Long.class)
                .single();
    }

    private void report(String featureCode, GeoPosition position, int battery, boolean locked, String fault) {
        readings++;
        telemetry.record(new TelemetryReading(
                fleet.code(featureCode),
                clock.instant().plusSeconds(readings).atOffset(ZoneOffset.UTC),
                battery,
                position.latitude(),
                position.longitude(),
                locked,
                fault));
    }

    /** The background's use, of the scenario's courier (read by the steps of HE-199 and HE-201). */
    long useId() {
        return useId;
    }

    /** The scooter reports, unlocked on the way, during the use (HE-199). */
    void reportDuringTheUse(String code, int battery) {
        report(code, Positions.north(POSITIONS.get("Aveiro"), 500), battery, false, null);
    }

    private ResponseSpec end(String token, long bookingId) {
        return client.patch()
                .uri("/api/v1/bookings/{id}", bookingId)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("status", "ENDED"))
                .exchange();
    }

    /** The token of the other courier logged in by a step of this class (for the steps of HE-201). */
    String otherCourierToken() {
        return otherCourierToken;
    }

    /** The ended use of the courier with no active use (for the steps of HE-201). */
    long otherCourierEndedUseId() {
        return otherCourierEndedUseId;
    }

    @Given("the courier has an active use of scooter {string} from store {string}")
    public void theCourierHasAnActiveUse(String code, String store) {
        clock.setTimeOfToday(NOON);
        locatedStore(store);
        fleet.storeHasAScooterThatIs(store, ScooterType.STANDARD, code, 80, ScooterState.IN_USE);
        useId = putBooking(idOf(accounts.loggedInEmail()), fleet.code(code), "IN_USE", at(LocalTime.of(11, 30)), null);
    }

    @Given("scooter {string} reports that it is locked {int} m from store {string} with battery {int} %")
    public void reportsLockedNearStore(String code, int metres, String store, int battery) {
        locatedStore(store);
        report(code, Positions.north(POSITIONS.get(store), metres), battery, true, null);
    }

    @Given("scooter {string} reports that it is locked at store {string}")
    public void reportsLockedAtStore(String code, String store) {
        locatedStore(store);
        report(code, POSITIONS.get(store), 60, true, null);
    }

    @Given("scooter {string} reports that it is unlocked {int} m from store {string}")
    public void reportsUnlockedNearStore(String code, int metres, String store) {
        locatedStore(store);
        report(code, Positions.north(POSITIONS.get(store), metres), 60, false, null);
    }

    @Given("scooter {string} reported a brake fault during the use")
    public void reportedABrakeFault(String code) {
        report(code, POSITIONS.get("Aveiro"), 60, false, "BRAKE");
    }

    /** BR7: the maximum use is 4 h, so the use started 4 h and this many minutes ago. */
    @Given("the use has {int} minutes of overtime")
    public void theUseHasOvertime(int minutes) {
        Instant startedAt = clock.instant().minus(Duration.ofHours(4)).minus(Duration.ofMinutes(minutes));
        jdbc.sql("UPDATE bookings SET started_at = :started WHERE id = :id")
                .param("started", Timestamp.from(startedAt))
                .param("id", useId)
                .update();
    }

    /** The chain manager changes the level in HE-483; until then it is the configured one. */
    @Given("the low-battery alert level is {int} %")
    public void theAlertLevelIs(int percent) {
        assertThat(lowBattery.alertLevelPercent()).isEqualTo(percent);
    }

    @Given("another courier of store {string} is logged in")
    public void anotherCourierIsLoggedIn(String store) {
        String email = "courier-" + UUID.randomUUID() + "@example.test";
        testAccounts.create(email, Role.COURIER, fleet.store(store));
        otherCourierToken = testAccounts.tokenOf(email, TestAccounts.PASSWORD);
    }

    /** The courier ended a use earlier today, and has none in progress. */
    @Given("a courier of store {string} with no active use is logged in")
    public void aCourierWithNoActiveUseIsLoggedIn(String store) {
        String email = "courier-" + UUID.randomUUID() + "@example.test";
        long storeId = fleet.store(store);
        testAccounts.create(email, Role.COURIER, storeId);
        String code = FleetTestData.uniqueCode();
        data.addScooter(storeId, code, ScooterType.STANDARD, ScooterState.AVAILABLE);
        otherCourierEndedUseId =
                putBooking(idOf(email), code, "ENDED", at(LocalTime.of(10, 0)), at(LocalTime.of(10, 30)));
        otherCourierToken = testAccounts.tokenOf(email, TestAccounts.PASSWORD);
    }

    @When("the courier ends the use")
    public void theCourierEndsTheUse() {
        response = end(accounts.accessToken(), useId);
    }

    @When("the other courier ends the use of scooter {string}")
    public void theOtherCourierEndsTheUse(String code) {
        accounts.lastResponse(end(otherCourierToken, useId));
    }

    @When("that courier ends their use")
    public void thatCourierEndsTheirUse() {
        response = end(otherCourierToken, otherCourierEndedUseId);
    }

    @Then("the use ends")
    public void theUseEnds() {
        response.expectStatus().isOk().expectBody().jsonPath("$.status").isEqualTo("ENDED");
    }

    /** The rule of the scenario (its tag @BR6 or @BR12), which the refusal must name. */
    private String scenarioRule;

    @Before
    public void ruleOfTheScenario(Scenario scenario) {
        scenarioRule = scenario.getSourceTagNames().stream()
                .filter(tag -> tag.matches("@BR\\d+"))
                .map(tag -> tag.substring(1))
                .findFirst()
                .orElse(null);
    }

    @Then("the end of the use is refused")
    public void theEndIsRefused() {
        if (scenarioRule == null) {
            throw new IllegalStateException("A refused end is tagged with the rule that refuses it");
        }
        response.expectStatus()
                .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT)
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.rule")
                .isEqualTo(scenarioRule);
    }

    @Then("scooter {string} is still in use")
    public void scooterIsStillInUse(String code) {
        assertThat(data.stateOf(fleet.code(code))).isEqualTo(ScooterState.IN_USE);
        assertThat(jdbc.sql("SELECT status FROM bookings WHERE id = :id")
                        .param("id", useId)
                        .query(String.class)
                        .single())
                .isEqualTo("IN_USE");
    }

    @Then("scooter {string} is in maintenance with an open ticket")
    public void scooterIsInMaintenanceWithAnOpenTicket(String code) {
        assertThat(data.stateOf(fleet.code(code))).isEqualTo(ScooterState.MAINTENANCE);
        assertThat(jdbc.sql("SELECT count(*) FROM maintenance_tickets WHERE scooter_code = :code AND status = 'OPEN'")
                        .param("code", fleet.code(code))
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);
    }

    @Then("the chain is charged € {int} for overtime")
    public void theChainIsCharged(int euros) {
        response.expectBody()
                .jsonPath("$.overtimeCharge.amount")
                .value(
                        Number.class,
                        amount -> assertThat(new BigDecimal(amount.toString()))
                                .isEqualByComparingTo(BigDecimal.valueOf(euros)))
                .jsonPath("$.overtimeCharge.currency")
                .isEqualTo("EUR")
                .jsonPath("$.overtimeCharge.chargedTo")
                .isEqualTo("CHAIN");
    }

    @Then("the courier is charged nothing")
    public void theCourierIsChargedNothing() {
        response.expectBody().jsonPath("$.overtimeCharge.chargedTo").isEqualTo("CHAIN");
    }

    @Then("the request is refused because there is no active use")
    public void theRequestIsRefusedBecauseThereIsNoActiveUse() {
        response.expectStatus().isNotFound();
    }
}
