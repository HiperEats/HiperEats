package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * Steps of {@code HE-201_report_a_problem.feature}. The use, the scooter and the couriers are those of
 * {@link EndUseSteps}; the problem is reported through the REST API, as an update of the booking.
 */
public class ReportProblemSteps {

    private final RestTestClient client;
    private final EndUseSteps uses;
    private final AccountSteps accounts;
    private final SeeAvailableScootersSteps fleet;
    private final FleetTestData data;
    private final JdbcClient jdbc;

    private ResponseSpec response;

    public ReportProblemSteps(
            RestTestClient client,
            EndUseSteps uses,
            AccountSteps accounts,
            SeeAvailableScootersSteps fleet,
            DataSource dataSource) {
        this.client = client;
        this.uses = uses;
        this.accounts = accounts;
        this.fleet = fleet;
        this.data = new FleetTestData(dataSource);
        this.jdbc = JdbcClient.create(dataSource);
    }

    private ResponseSpec report(String token, long bookingId, String problem) {
        return client.patch()
                .uri("/api/v1/bookings/{id}", bookingId)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("problem", problem))
                .exchange();
    }

    private String scooterOfTheUse() {
        return jdbc.sql("SELECT scooter_code FROM bookings WHERE id = :id")
                .param("id", uses.useId())
                .query(String.class)
                .single();
    }

    private String problemOfTheUse() {
        return jdbc.sql("SELECT problem FROM bookings WHERE id = :id")
                .param("id", uses.useId())
                .query(String.class)
                .optional()
                .orElse(null);
    }

    @Given("the courier reports the problem {string}")
    public void theCourierReportsTheProblem(String problem) {
        response = report(accounts.accessToken(), uses.useId(), problem);
        // A report that failed would leave the next steps of the scenario with nothing to check.
        response.expectStatus().isOk();
    }

    @When("the other courier reports the problem {string} on the use of scooter {string}")
    public void theOtherCourierReportsTheProblem(String problem, String code) {
        // The use the step names is the one the request goes to: the scenario's courier's use of that scooter.
        assertThat(scooterOfTheUse()).isEqualTo(fleet.code(code));
        accounts.lastResponse(report(uses.otherCourierToken(), uses.useId(), problem));
    }

    @When("that courier reports the problem {string} on their use")
    public void thatCourierReportsTheProblem(String problem) {
        response = report(uses.otherCourierToken(), uses.otherCourierEndedUseId(), problem);
    }

    @Then("the problem is recorded on the use")
    public void theProblemIsRecorded() {
        response.expectStatus().isOk().expectBody().jsonPath("$.status").isEqualTo("IN_USE");
        assertThat(problemOfTheUse()).isEqualTo("The brakes are loose");
    }

    @Then("no problem is recorded on the use")
    public void noProblemIsRecorded() {
        assertThat(problemOfTheUse()).isNull();
    }

    @Then("the report is refused because the use is not in progress")
    public void theReportIsRefused() {
        response.expectStatus().isEqualTo(409);
    }

    @Then("scooter {string} is in maintenance with an open ticket for the problem {string}")
    public void scooterIsInMaintenanceWithATicketForTheProblem(String code, String problem) {
        assertThat(data.stateOf(fleet.code(code))).isEqualTo(ScooterState.MAINTENANCE);
        assertThat(jdbc.sql("SELECT reason, description, booking_id FROM maintenance_tickets"
                                + " WHERE scooter_code = :code AND status = 'OPEN'")
                        .param("code", fleet.code(code))
                        .query((row, number) -> row.getString("reason") + "|" + row.getString("description") + "|"
                                + row.getLong("booking_id"))
                        .list())
                .containsExactly("COURIER_REPORT|" + problem + "|" + uses.useId());
    }

    @Then("nothing is charged for the use")
    public void nothingIsChargedForTheUse() {
        assertThat(jdbc.sql("SELECT count(*) FROM charges WHERE booking_id = :id")
                        .param("id", uses.useId())
                        .query(Integer.class)
                        .single())
                .isZero();
    }
}
