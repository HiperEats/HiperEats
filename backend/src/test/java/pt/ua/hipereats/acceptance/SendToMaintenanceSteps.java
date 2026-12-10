package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.TestClock;

/**
 * Steps of {@code HE-200_send_to_maintenance.feature}. The scooter is the one of {@link
 * ScenarioScooterSteps} and the user the one of {@link AccountSteps}; the scooter is sent through the
 * REST API.
 */
public class SendToMaintenanceSteps {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    /** The reason of the scenarios that are not about it. */
    private static final String SOME_REASON = "Brake lever is loose";

    /** The answer to each reason a scooter is not sent for (HE-200 acceptance criteria). */
    private static final Map<String, Refusal> REFUSALS = Map.of(
            "it is not available", new Refusal(HttpStatus.CONFLICT, "Scooter state change refused"),
            "it does not exist", new Refusal(HttpStatus.NOT_FOUND, "Scooter not found"),
            "the reason is empty", new Refusal(HttpStatus.BAD_REQUEST, "Bad Request"));

    private final RestTestClient client;
    private final ScenarioScooterSteps scooter;
    private final AccountSteps accounts;
    private final TestClock clock;

    private ResponseSpec response;

    public SendToMaintenanceSteps(
            RestTestClient client, ScenarioScooterSteps scooter, AccountSteps accounts, TestClock clock) {
        this.client = client;
        this.scooter = scooter;
        this.accounts = accounts;
        this.clock = clock;
    }

    /** The day of a deadline, counted from the day the ticket was opened. */
    @ParameterType("the same day|the next day")
    public int daysLater(String day) {
        return day.equals("the next day") ? 1 : 0;
    }

    private void send(String code, String reason) {
        response = client.post()
                .uri("/api/v1/maintenance-tickets")
                .header("Authorization", scooter.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("scooterCode", code, "reason", reason))
                .exchange();
        accounts.lastResponse(response);
    }

    @When("the user sends the scooter to maintenance")
    public void theUserSendsTheScooter() {
        send(scooter.code(), SOME_REASON);
    }

    @When("the user sends the scooter to maintenance with the reason {string}")
    public void theUserSendsTheScooterWithTheReason(String reason) {
        send(scooter.code(), reason);
    }

    @When("the user sends a scooter that does not exist to maintenance")
    public void theUserSendsAScooterThatDoesNotExist() {
        send(FleetTestData.uniqueCode(), SOME_REASON);
    }

    @When("a client sends the scooter to maintenance without logging in")
    public void aClientSendsTheScooterWithoutLoggingIn() {
        accounts.lastResponse(client.post()
                .uri("/api/v1/maintenance-tickets")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("scooterCode", scooter.code(), "reason", SOME_REASON))
                .exchange());
    }

    @Then("a maintenance ticket is open for the scooter with the reason {string}")
    public void aMaintenanceTicketIsOpen(String reason) {
        response.expectStatus()
                .isCreated()
                .expectHeader()
                .valueMatches("Location", ".*/api/v1/maintenance-tickets/\\d+")
                .expectBody()
                .jsonPath("$.scooterCode")
                .isEqualTo(scooter.code())
                .jsonPath("$.reason")
                .isEqualTo("OPERATOR_REPORT")
                .jsonPath("$.description")
                .isEqualTo(reason)
                .jsonPath("$.status")
                .isEqualTo("OPEN");
    }

    @Then("the maintenance ticket is due at {time} {daysLater}")
    public void theMaintenanceTicketIsDueAt(LocalTime time, int daysLater) {
        LocalDate openedOn = clock.today();
        response.expectStatus()
                .isCreated()
                .expectBody()
                .jsonPath("$.dueAt")
                .value(
                        String.class,
                        dueAt -> assertThat(Instant.parse(dueAt).atZone(LISBON).toLocalDateTime())
                                .isEqualTo(openedOn.plusDays(daysLater).atTime(time)));
    }

    @Then("the scooter is not sent to maintenance because {}")
    public void theScooterIsNotSentBecause(String reason) {
        Refusal refusal = REFUSALS.get(reason);
        if (refusal == null) {
            throw new IllegalArgumentException("Unknown reason: " + reason);
        }
        response.expectStatus()
                .isEqualTo(refusal.status())
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title")
                .isEqualTo(refusal.title());
    }

    /** @param title tells, for example, an unknown scooter from an address that does not exist */
    private record Refusal(HttpStatus status, String title) {}
}
