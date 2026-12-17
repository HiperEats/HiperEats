package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.RecordingScooterCommandSender;
import pt.ua.hipereats.TestAccounts;
import pt.ua.hipereats.TestClock;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/**
 * Steps of {@code HE-32_start_use.feature}. The stores and scooters of the feature are those of
 * {@link SeeAvailableScootersSteps} (names local to the scenario); shifts, the other courier's
 * bookings and reservations are loaded as data, and the use is started through the REST API.
 */
public class StartUseSteps {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    /** The status code of each reason a use is refused for (HE-32 acceptance criteria). */
    private static final Map<String, Refusal> REFUSALS = Map.of(
            "it is outside the shift", new Refusal(HttpStatus.UNPROCESSABLE_CONTENT, "BR3"),
            "the courier already has an active booking", new Refusal(HttpStatus.UNPROCESSABLE_CONTENT, "BR4"),
            "the battery is not enough", new Refusal(HttpStatus.UNPROCESSABLE_CONTENT, "BR1"),
            "the address is outside the radius", new Refusal(HttpStatus.UNPROCESSABLE_CONTENT, "BR2"),
            "it needs a long-range scooter", new Refusal(HttpStatus.UNPROCESSABLE_CONTENT, "BR14"),
            "the scooter belongs to another store", new Refusal(HttpStatus.UNPROCESSABLE_CONTENT, "BR6"),
            "the scooter is not available", new Refusal(HttpStatus.CONFLICT, null),
            "the scooter does not exist", new Refusal(HttpStatus.NOT_FOUND, null));

    private final RestTestClient client;
    private final SeeAvailableScootersSteps fleet;
    private final AccountSteps accounts;
    private final TestAccounts testAccounts;
    private final TestClock clock;
    private final RecordingScooterCommandSender commands;
    private final FleetTestData data;
    private final JdbcClient jdbc;

    private LocalTime shiftStart;
    private LocalTime shiftEnd;
    /** The id of the logged-in courier's shift, once loaded. */
    private Long shiftId;

    private ResponseSpec response;
    private final List<HttpStatus> bothStatuses = new ArrayList<>();
    private String otherCourierToken;

    public StartUseSteps(
            RestTestClient client,
            SeeAvailableScootersSteps fleet,
            AccountSteps accounts,
            TestAccounts testAccounts,
            TestClock clock,
            RecordingScooterCommandSender commands,
            DataSource dataSource) {
        this.client = client;
        this.fleet = fleet;
        this.accounts = accounts;
        this.testAccounts = testAccounts;
        this.clock = clock;
        this.commands = commands;
        this.data = new FleetTestData(dataSource);
        this.jdbc = JdbcClient.create(dataSource);
    }

    @Given("a courier who works at store {string} with a shift from {time} to {time}")
    public void aCourierWithAShift(String store, LocalTime from, LocalTime to) {
        fleet.aCourierWhoWorksAtStore(store);
        shiftStart = from;
        shiftEnd = to;
    }

    private long idOf(String email) {
        return jdbc.sql("SELECT id FROM user_accounts WHERE email = :email")
                .param("email", email)
                .query(Long.class)
                .single();
    }

    private Instant today(LocalTime time) {
        return clock.today().atTime(time).atZone(LISBON).toInstant();
    }

    private long addShift(long courierId) {
        data.addShift(courierId, today(shiftStart), today(shiftEnd));
        return jdbc.sql("SELECT id FROM shifts WHERE courier_id = :courier AND starts_at = :start")
                .param("courier", courierId)
                .param("start", Timestamp.from(today(shiftStart)))
                .query(Long.class)
                .single();
    }

    /** The shift of the background, loaded once the courier has logged in (it needs the account). */
    private long courierShift() {
        if (shiftId == null) {
            shiftId = addShift(courierId());
        }
        return shiftId;
    }

    private long courierId() {
        return idOf(accounts.loggedInEmail());
    }

    private ResponseSpec startUse(String token, String featureCode, BigDecimal distanceKm) {
        Map<String, Object> body = new HashMap<>();
        body.put("scooterCode", fleet.code(featureCode));
        if (distanceKm != null) {
            // HE-215: the delivery is an order of the generator at that distance.
            body.put(
                    "orderId",
                    data.addOrderFor(fleet.code(featureCode), accounts.loggedInEmail(), distanceKm, clock.instant()));
        }
        return client.post()
                .uri("/api/v1/bookings")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange();
    }

    private void putBooking(
            long courierId, String code, String status, Instant reservedAt, Instant startedAt, BigDecimal distanceKm) {
        jdbc.sql(
                        "INSERT INTO bookings (courier_id, scooter_code, status, delivery_address, delivery_distance_km,"
                                + " shift_id, reserved_at, started_at)"
                                + " VALUES (:courier, :code, :status, 'Rua Direita 10, Aveiro', :km, :shift, :reserved, :started)")
                .param("courier", courierId)
                .param("code", code)
                .param("status", status)
                .param("km", distanceKm)
                .param("shift", courierShift())
                .param("reserved", reservedAt == null ? null : Timestamp.from(reservedAt))
                .param("started", startedAt == null ? null : Timestamp.from(startedAt))
                .update();
    }

    @Given("the courier already has an active {word} of another scooter")
    public void theCourierAlreadyHasAnActiveBooking(String booking) {
        boolean use = booking.equals("use");
        String other = "OTHER-" + UUID.randomUUID();
        fleet.storeHasAScooterThatIs(
                fleetStoreOfCourier(),
                ScooterType.STANDARD,
                other,
                80,
                use ? ScooterState.IN_USE : ScooterState.RESERVED);
        Instant now = clock.instant();
        putBooking(
                courierId(),
                fleet.code(other),
                use ? "IN_USE" : "RESERVED",
                use ? null : now,
                use ? now : null,
                BigDecimal.ONE);
    }

    /** The courier's store as the feature names it ("Aveiro"). */
    private String fleetStoreOfCourier() {
        return fleet.courierStoreName();
    }

    @Given("the courier reserved {string} at {time} for a delivery {bigdecimal} km away")
    public void theCourierReserved(String code, LocalTime at, BigDecimal distanceKm) {
        jdbc.sql("UPDATE scooters SET state = 'RESERVED' WHERE code = :code")
                .param("code", fleet.code(code))
                .update();
        putBooking(courierId(), fleet.code(code), "RESERVED", today(at), null, distanceKm);
    }

    @Given("scooter {string} is in maintenance")
    public void scooterIsInMaintenance(String code) {
        jdbc.sql("UPDATE scooters SET state = 'MAINTENANCE' WHERE code = :code")
                .param("code", fleet.code(code))
                .update();
    }

    @Given("another courier of store {string} is on shift")
    public void anotherCourierIsOnShift(String store) {
        String email = "courier-" + UUID.randomUUID() + "@example.test";
        testAccounts.create(email, Role.COURIER, fleet.store(store));
        addShift(idOf(email));
        otherCourierToken = testAccounts.tokenOf(email, TestAccounts.PASSWORD);
    }

    @When("the courier starts a use of {string} for a delivery {bigdecimal} km away")
    public void theCourierStartsAUse(String code, BigDecimal distanceKm) {
        courierShift();
        response = startUse(accounts.accessToken(), code, distanceKm);
    }

    @When("the courier starts the use of {string} at {time}")
    public void theCourierStartsTheUseAt(String code, LocalTime time) {
        courierShift();
        clock.setTimeOfToday(time);
        response = startUse(accounts.accessToken(), code, null);
    }

    @When("the user starts a use of {string} for a delivery {bigdecimal} km away")
    public void theUserStartsAUse(String code, BigDecimal distanceKm) {
        accounts.lastResponse(startUse(accounts.accessToken(), code, distanceKm));
    }

    @When("both couriers start a use of {string} for a delivery {bigdecimal} km away at the same time")
    public void bothCouriersStartAUse(String code, BigDecimal distanceKm) throws Exception {
        courierShift();
        CountDownLatch go = new CountDownLatch(1);
        List<Callable<HttpStatus>> calls = List.of(
                () -> race(go, accounts.accessToken(), code, distanceKm),
                () -> race(go, otherCourierToken, code, distanceKm));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<HttpStatus>> futures = new ArrayList<>();
            for (Callable<HttpStatus> call : calls) {
                futures.add(pool.submit(call));
            }
            go.countDown();
            for (Future<HttpStatus> future : futures) {
                bothStatuses.add(future.get());
            }
        } finally {
            pool.shutdown();
        }
    }

    private HttpStatus race(CountDownLatch go, String token, String code, BigDecimal distanceKm)
            throws InterruptedException {
        go.await();
        return HttpStatus.valueOf(
                startUse(token, code, distanceKm).returnResult().getStatus().value());
    }

    @Then("^the use (starts|is refused because .+)$")
    public void theUse(String result) {
        if (result.equals("starts")) {
            response.expectStatus()
                    .isCreated()
                    .expectHeader()
                    .exists("Location")
                    .expectBody()
                    .jsonPath("$.status")
                    .isEqualTo("IN_USE");
            return;
        }
        String prefix = "is refused because ";
        Refusal refusal = result.startsWith(prefix) ? REFUSALS.get(result.substring(prefix.length())) : null;
        if (refusal == null) {
            throw new IllegalArgumentException("Unknown result: " + result);
        }
        var body = response.expectStatus()
                .isEqualTo(refusal.status())
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody();
        if (refusal.rule() != null) {
            body.jsonPath("$.rule").isEqualTo(refusal.rule());
        }
    }

    @Then("scooter {string} is in use")
    public void scooterIsInUse(String code) {
        assertThat(data.stateOf(fleet.code(code))).isEqualTo(ScooterState.IN_USE);
    }

    @Then("scooter {string} is still available")
    public void scooterIsStillAvailable(String code) {
        assertThat(data.stateOf(fleet.code(code))).isEqualTo(ScooterState.AVAILABLE);
        assertThat(commands.unlocked()).doesNotContain(fleet.code(code));
    }

    @Then("the platform sends an unlock command to {string}")
    public void thePlatformSendsAnUnlockCommand(String code) {
        assertThat(commands.unlocked()).containsOnlyOnce(fleet.code(code));
    }

    @Then("exactly one use starts")
    public void exactlyOneUseStarts() {
        assertThat(bothStatuses).containsOnlyOnce(HttpStatus.CREATED);
    }

    @Then("the other courier is told that the scooter is not available")
    public void theOtherCourierIsToldTheScooterIsNotAvailable() {
        assertThat(bothStatuses).containsExactlyInAnyOrder(HttpStatus.CREATED, HttpStatus.CONFLICT);
    }

    /** Loads the logged-in courier's shift, for the reservation steps (HE-33). */
    void loadCourierShift() {
        courierShift();
    }

    /** The statuses of the two couriers who raced for the same scooter (also used by HE-33). */
    List<HttpStatus> raceStatuses() {
        return bothStatuses;
    }

    /** The token of the other courier of the store, once created (also used by HE-33). */
    String otherCourierToken() {
        return otherCourierToken;
    }

    private record Refusal(HttpStatus status, String rule) {}
}
