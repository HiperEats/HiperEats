package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.TestAccounts;
import pt.ua.hipereats.TestClock;
import pt.ua.hipereats.application.port.in.ExpireReservationsUseCase;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.booking.ReservationRule;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * Steps of {@code HE-33_reserve_scooter.feature}. The stores, scooters, shifts and the courier's
 * login are those of the other features' steps; the reservation is made through the REST API.
 */
public class ReserveScooterSteps {

    /** The status code of each reason a reservation is refused for (HE-33 acceptance criteria). */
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
    private final StartUseSteps startUse;
    private final ExpireReservationsUseCase expire;
    private final ReservationRule reservationRule;
    private final FleetTestData data;
    private final JdbcClient jdbc;
    private final TestClock clock;

    private ResponseSpec response;

    public ReserveScooterSteps(
            RestTestClient client,
            SeeAvailableScootersSteps fleet,
            AccountSteps accounts,
            TestAccounts testAccounts,
            StartUseSteps startUse,
            ExpireReservationsUseCase expire,
            ReservationRule reservationRule,
            DataSource dataSource,
            TestClock clock) {
        this.client = client;
        this.clock = clock;
        this.fleet = fleet;
        this.accounts = accounts;
        this.testAccounts = testAccounts;
        this.startUse = startUse;
        this.expire = expire;
        this.reservationRule = reservationRule;
        this.data = new FleetTestData(dataSource);
        this.jdbc = JdbcClient.create(dataSource);
    }

    @Given("the reservation validity is {int} minutes")
    public void theReservationValidityIs(int minutes) {
        // BR5: the rule the application runs with, not a copy of the number.
        assertThat(reservationRule.validity()).isEqualTo(Duration.ofMinutes(minutes));
    }

    private ResponseSpec reserve(String token, String featureCode, BigDecimal distanceKm) {
        return client.post()
                .uri("/api/v1/bookings/reservations")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "scooterCode",
                        fleet.code(featureCode),
                        "orderId",
                        // HE-215: the delivery is an order of the generator at that distance.
                        data.addOrderFor(
                                fleet.code(featureCode), accounts.loggedInEmail(), distanceKm, clock.instant())))
                .exchange();
    }

    @When("the courier reserves {string} for a delivery {bigdecimal} km away")
    public void theCourierReserves(String code, BigDecimal distanceKm) {
        startUse.loadCourierShift();
        response = reserve(accounts.accessToken(), code, distanceKm);
    }

    @When("the user reserves {string} for a delivery {bigdecimal} km away")
    public void theUserReserves(String code, BigDecimal distanceKm) {
        accounts.lastResponse(reserve(accounts.accessToken(), code, distanceKm));
    }

    @When("both couriers reserve {string} for a delivery {bigdecimal} km away at the same time")
    public void bothCouriersReserve(String code, BigDecimal distanceKm) throws Exception {
        startUse.loadCourierShift();
        CountDownLatch go = new CountDownLatch(1);
        List<Callable<HttpStatus>> calls = List.of(
                () -> race(go, accounts.accessToken(), code, distanceKm),
                () -> race(go, startUse.otherCourierToken(), code, distanceKm));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<HttpStatus>> futures = new ArrayList<>();
            for (Callable<HttpStatus> call : calls) {
                futures.add(pool.submit(call));
            }
            go.countDown();
            for (Future<HttpStatus> future : futures) {
                startUse.raceStatuses().add(future.get());
            }
        } finally {
            pool.shutdown();
        }
    }

    private HttpStatus race(CountDownLatch go, String token, String code, BigDecimal distanceKm)
            throws InterruptedException {
        go.await();
        return HttpStatus.valueOf(
                reserve(token, code, distanceKm).returnResult().getStatus().value());
    }

    @Then("another courier of store {string} does not see {string} among the available scooters")
    public void anotherCourierDoesNotSee(String store, String code) {
        String email = "courier-" + UUID.randomUUID() + "@example.test";
        testAccounts.create(email, Role.COURIER, fleet.store(store));
        String token = testAccounts.tokenOf(email, TestAccounts.PASSWORD);
        List<Map<String, Object>> listed = client.get()
                .uri(
                        "/api/v1/scooters?available=true&orderId={order}",
                        data.addOrder(fleet.store(store), "Rua Direita 10, Aveiro", BigDecimal.ONE, clock.instant()))
                .header("Authorization", "Bearer " + token)
                .exchange()
                .expectStatus()
                .isOk()
                .returnResult(new ParameterizedTypeReference<List<Map<String, Object>>>() {})
                .getResponseBody();
        assertThat(data.stateOf(fleet.code(code))).isEqualTo(ScooterState.RESERVED);
        assertThat(listed.stream().map(scooter -> scooter.get("code")).toList()).doesNotContain(fleet.code(code));
    }

    @Then("the reservation is {}")
    public void theReservation(String result) {
        if (result.equals("accepted")) {
            response.expectStatus()
                    .isCreated()
                    .expectHeader()
                    .exists("Location")
                    .expectBody()
                    .jsonPath("$.status")
                    .isEqualTo("RESERVED");
            return;
        }
        if (result.equals("cancelled")) {
            // HE-38: the cancellation itself is sent in CancelReservationSteps; this checks the booking.
            assertThat(lastStatusOfLoggedInCourier()).isEqualTo("CANCELLED");
            return;
        }
        String prefix = "refused because ";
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

    @Then("exactly one reservation is accepted")
    public void exactlyOneReservationIsAccepted() {
        assertThat(startUse.raceStatuses()).containsExactlyInAnyOrder(HttpStatus.CREATED, HttpStatus.CONFLICT);
    }

    @Then("scooter {string} is reserved")
    public void scooterIsReserved(String code) {
        assertThat(data.stateOf(fleet.code(code))).isEqualTo(ScooterState.RESERVED);
    }

    @Then("scooter {string} is available")
    public void scooterIsAvailable(String code) {
        assertThat(data.stateOf(fleet.code(code))).isEqualTo(ScooterState.AVAILABLE);
    }

    @Then("the reservation has expired")
    public void theReservationHasExpired() {
        expire.expireReservations();
        assertThat(lastStatusOfLoggedInCourier()).isEqualTo("EXPIRED");
    }

    /** The status of the logged-in courier's latest booking. */
    private String lastStatusOfLoggedInCourier() {
        return jdbc.sql("SELECT status FROM bookings WHERE courier_id = :courier ORDER BY id DESC LIMIT 1")
                .param("courier", idOf(accounts.loggedInEmail()))
                .query(String.class)
                .single();
    }

    private long idOf(String email) {
        return jdbc.sql("SELECT id FROM user_accounts WHERE email = :email")
                .param("email", email)
                .query(Long.class)
                .single();
    }

    private record Refusal(HttpStatus status, String rule) {}
}
