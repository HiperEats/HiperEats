package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.Locale;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.TestAccounts;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * The operator assigns the scenario's maintenance ticket to a technician: steps of
 * {@code HE-202_assign_ticket.feature}.
 */
public class TicketSteps {

    private final RestTestClient client;
    private final AccountSteps accounts;
    private final TestAccounts testAccounts;
    private final FleetTestData fleet;
    private final JdbcTemplate jdbc;

    /** The ticket of the scenario, opened in the background. */
    private long ticketId;
    private ResponseSpec response;

    public TicketSteps(
            RestTestClient client, AccountSteps accounts, TestAccounts testAccounts, DataSource dataSource) {
        this.client = client;
        this.accounts = accounts;
        this.testAccounts = testAccounts;
        this.fleet = new FleetTestData(dataSource);
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Given("an open maintenance ticket for a scooter")
    public void anOpenMaintenanceTicketForAScooter() {
        String code = fleet.addScooter(fleet.createStore(10), ScooterState.MAINTENANCE);
        ticketId = jdbc.queryForObject(
                """
                INSERT INTO maintenance_tickets (scooter_code, reason, status, opened_at)
                VALUES (?, 'LOW_BATTERY', 'OPEN', now()) RETURNING id
                """,
                Long.class,
                code);
    }

    @Given("the maintenance ticket is resolved")
    public void theMaintenanceTicketIsResolved() {
        jdbc.update("UPDATE maintenance_tickets SET status = 'RESOLVED' WHERE id = ?", ticketId);
    }

    @Given("an active technician account {string} at another store")
    public void anActiveTechnicianAccountAtAnotherStore(String email) {
        long store = fleet.createStore("Store " + UUID.randomUUID(), 20);
        testAccounts.create(email, Role.TECHNICIAN, store);
    }

    @Given("the technician {string} is deactivated")
    public void theTechnicianIsDeactivated(String email) {
        jdbc.update("UPDATE user_accounts SET active = false WHERE email = ?", email);
    }

    @When("the operator assigns the ticket to {string}")
    public void theOperatorAssignsTheTicketTo(String email) {
        response = assign(accounts.accessToken(), ticketId, idOf(email));
    }

    @When("the logged-in user assigns the ticket to {string}")
    public void theLoggedInUserAssignsTheTicketTo(String email) {
        response = assign(accounts.accessToken(), ticketId, idOf(email));
    }

    @When("the operator assigns a ticket that does not exist to {string}")
    public void theOperatorAssignsATicketThatDoesNotExistTo(String email) {
        response = assign(accounts.accessToken(), Long.MAX_VALUE, idOf(email));
    }

    @When("a client assigns the ticket without logging in")
    public void aClientAssignsTheTicketWithoutLoggingIn() {
        response = client.patch()
                .uri("/api/v1/maintenance-tickets/{id}", ticketId)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"technicianId": 1}
                        """)
                .exchange();
    }

    @Then("the assignment succeeds")
    public void theAssignmentSucceeds() {
        response.expectStatus().isOk();
    }

    @Then("the assignment is refused with status {int}")
    public void theAssignmentIsRefusedWithStatus(int status) {
        response.expectStatus().isEqualTo(status).expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Then("the assignment is refused as not authenticated")
    public void theAssignmentIsRefusedAsNotAuthenticated() {
        response.expectStatus().isUnauthorized();
    }

    @Then("the ticket is assigned to {string}")
    public void theTicketIsAssignedTo(String email) {
        assertThat(statusOfTicket()).isEqualTo("ASSIGNED");
        assertThat(jdbc.queryForObject(
                        "SELECT technician_id FROM maintenance_tickets WHERE id = ?", Long.class, ticketId))
                .isEqualTo(idOf(email));
    }

    @Then("the ticket is still {word}")
    public void theTicketIsStill(String status) {
        assertThat(statusOfTicket()).isEqualTo(status.toUpperCase(Locale.ROOT));
    }

    private ResponseSpec assign(String token, long ticket, long technicianId) {
        return client.patch()
                .uri("/api/v1/maintenance-tickets/{id}", ticket)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"technicianId": %d}
                        """.formatted(technicianId))
                .exchange();
    }

    private long idOf(String email) {
        return jdbc.queryForObject("SELECT id FROM user_accounts WHERE email = ?", Long.class, email);
    }

    private String statusOfTicket() {
        return jdbc.queryForObject("SELECT status FROM maintenance_tickets WHERE id = ?", String.class, ticketId);
    }
}
