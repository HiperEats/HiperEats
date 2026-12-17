package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * Steps of {@code HE-38_cancel_reservation.feature}. The reservations are made and started through the
 * REST API, and the cancellation is sent to it; the time of the scenario is the clock's. The database is
 * read only to check what the scenario says about the bookings and the scooters.
 */
public class CancelReservationSteps {

    /** A time inside the shift of the feature's background (18:00 to 22:00), when a courier reserves. */
    private static final LocalTime DURING_SHIFT = LocalTime.of(18, 30);

    /** An id that no booking has. */
    private static final long NO_BOOKING = Long.MAX_VALUE;

    /** The status code and rule of each reason a cancellation is refused for (HE-38 acceptance criteria). */
    private static final Map<String, Refusal> REFUSALS = Map.of(
            "the reservation is no longer active", new Refusal(HttpStatus.CONFLICT, "BR5"),
            "the reservation does not exist", new Refusal(HttpStatus.NOT_FOUND, null));

    private final RestTestClient client;
    private final SeeAvailableScootersSteps fleet;
    private final AccountSteps accounts;
    private final TestAccounts testAccounts;
    private final StartUseSteps startUse;
    private final TestClock clock;
    private final FleetTestData data;
    private final JdbcClient jdbc;

    /** The booking of the other courier's reservation, once made. */
    private long otherCouriersBooking;

    private ResponseSpec response;

    public CancelReservationSteps(
            RestTestClient client,
            SeeAvailableScootersSteps fleet,
            AccountSteps accounts,
            TestAccounts testAccounts,
            StartUseSteps startUse,
            TestClock clock,
            DataSource dataSource) {
        this.client = client;
        this.fleet = fleet;
        this.accounts = accounts;
        this.testAccounts = testAccounts;
        this.startUse = startUse;
        this.clock = clock;
        this.data = new FleetTestData(dataSource);
        this.jdbc = JdbcClient.create(dataSource);
    }

    @Given("the courier has reserved scooter {string}")
    public void theCourierHasReservedScooter(String code) {
        clock.setTimeOfToday(DURING_SHIFT);
        startUse.loadCourierShift();
        reserve(accounts.accessToken(), fleet.code(code)).expectStatus().isCreated();
    }

    @Given("the courier started the use of {string} at {time}")
    public void theCourierStartedTheUseAt(String code, LocalTime time) {
        startUse.theCourierStartsTheUseAt(code, time);
        assertThat(lastStatus()).isEqualTo("IN_USE");
    }

    @Given("another courier of store {string} has reserved scooter {string}")
    public void anotherCourierHasReservedScooter(String store, String code) {
        startUse.anotherCourierIsOnShift(store);
        clock.setTimeOfToday(DURING_SHIFT);
        reserve(startUse.otherCourierToken(), fleet.code(code)).expectStatus().isCreated();
        otherCouriersBooking = latestBookingOf(fleet.code(code));
    }

    @When("the courier cancels the reservation")
    public void theCourierCancelsTheReservation() {
        cancel(latestBookingOfLoggedInCourier());
    }

    @When("the courier cancels the reservation at {time}")
    public void theCourierCancelsTheReservationAt(LocalTime time) {
        clock.setTimeOfToday(time);
        cancel(latestBookingOfLoggedInCourier());
    }

    @When("the courier cancels a reservation that does not exist")
    public void theCourierCancelsAReservationThatDoesNotExist() {
        cancel(NO_BOOKING);
    }

    @When("the courier cancels the reservation of the other courier")
    public void theCourierCancelsTheReservationOfTheOtherCourier() {
        cancel(otherCouriersBooking);
    }

    @Then("the cancellation {}")
    public void theCancellation(String result) {
        if (result.equals("succeeds")) {
            response.expectStatus().isOk().expectBody().jsonPath("$.status").isEqualTo("CANCELLED");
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

    @Then("another courier of store {string} sees {string} among the available scooters")
    public void anotherCourierSees(String store, String code) {
        assertThat(availableCodesSeenByANewCourier(store)).contains(fleet.code(code));
    }

    @Then("scooter {string} is still reserved")
    public void scooterIsStillReserved(String code) {
        assertThat(data.stateOf(fleet.code(code))).isEqualTo(ScooterState.RESERVED);
    }

    private void cancel(long bookingId) {
        response = client.delete()
                .uri("/api/v1/bookings/reservations/{id}", bookingId)
                .header("Authorization", "Bearer " + accounts.accessToken())
                .exchange();
        // "the request is forbidden" (AccountSteps) reads the last response of the courier's requests.
        accounts.lastResponse(response);
    }

    private ResponseSpec reserve(String token, String scooterCode) {
        return client.post()
                .uri("/api/v1/bookings/reservations")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "scooterCode",
                        scooterCode,
                        "orderId",
                        data.addOrderFor(scooterCode, accounts.loggedInEmail(), BigDecimal.ONE, clock.instant())))
                .exchange();
    }

    /** The codes of the available scooters a courier of the store, created for the step, is shown. */
    private List<Object> availableCodesSeenByANewCourier(String store) {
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
        return listed.stream().map(scooter -> scooter.get("code")).toList();
    }

    private long loggedInCourierId() {
        return jdbc.sql("SELECT id FROM user_accounts WHERE email = :email")
                .param("email", accounts.loggedInEmail())
                .query(Long.class)
                .single();
    }

    private long latestBookingOfLoggedInCourier() {
        return jdbc.sql("SELECT id FROM bookings WHERE courier_id = :courier ORDER BY id DESC LIMIT 1")
                .param("courier", loggedInCourierId())
                .query(Long.class)
                .single();
    }

    private long latestBookingOf(String scooterCode) {
        return jdbc.sql("SELECT id FROM bookings WHERE scooter_code = :code ORDER BY id DESC LIMIT 1")
                .param("code", scooterCode)
                .query(Long.class)
                .single();
    }

    private String lastStatus() {
        return jdbc.sql("SELECT status FROM bookings WHERE id = :id")
                .param("id", latestBookingOfLoggedInCourier())
                .query(String.class)
                .single();
    }

    private record Refusal(HttpStatus status, String rule) {}
}
