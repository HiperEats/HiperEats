package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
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
 * The maintenance ticket of the scenario: an operator assigns it to a technician (steps of
 * {@code HE-202_assign_ticket.feature}), and it is closed (steps of {@code HE-203_close_ticket.feature}), with the
 * damage found charged to the chain (steps of {@code HE-205_charge_damage.feature}).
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

    public TicketSteps(RestTestClient client, AccountSteps accounts, TestAccounts testAccounts, DataSource dataSource) {
        this.client = client;
        this.accounts = accounts;
        this.testAccounts = testAccounts;
        this.fleet = new FleetTestData(dataSource);
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Given("an open maintenance ticket for a scooter")
    public void anOpenMaintenanceTicketForAScooter() {
        String code = fleet.addScooter(fleet.createStore(10), ScooterState.MAINTENANCE);
        ticketId = jdbc.queryForObject("""
                INSERT INTO maintenance_tickets (scooter_code, reason, status, opened_at, due_at)
                VALUES (?, 'LOW_BATTERY', 'OPEN', now(), now() + INTERVAL '2 hours') RETURNING id
                """, Long.class, code);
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

    @Given("the ticket is already assigned to the logged-in user")
    public void theTicketIsAlreadyAssignedToTheLoggedInUser() {
        assignInDatabase(accounts.loggedInEmail());
    }

    @Given("the ticket is already assigned to {string}")
    public void theTicketIsAlreadyAssignedTo(String email) {
        assignInDatabase(email);
    }

    @Given("the ticket is past its SLA deadline")
    public void theTicketIsPastItsSlaDeadline() {
        jdbc.update("UPDATE maintenance_tickets SET due_at = now() - INTERVAL '1 hour' WHERE id = ?", ticketId);
    }

    @When("the logged-in user closes the ticket")
    public void theLoggedInUserClosesTheTicket() {
        response = close(accounts.accessToken());
    }

    @When("a client closes the ticket without logging in")
    public void aClientClosesTheTicketWithoutLoggingIn() {
        response = client.patch()
                .uri("/api/v1/maintenance-tickets/{id}", ticketId)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"status": "RESOLVED"}
                        """)
                .exchange();
    }

    @Then("the closing succeeds")
    public void theClosingSucceeds() {
        response.expectStatus().isOk();
    }

    @Then("the closing is refused with status {int}")
    public void theClosingIsRefusedWithStatus(int status) {
        response.expectStatus().isEqualTo(status).expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Then("the closing is refused as not authenticated")
    public void theClosingIsRefusedAsNotAuthenticated() {
        response.expectStatus().isUnauthorized();
    }

    @Then("the scooter of the ticket is available again")
    public void theScooterOfTheTicketIsAvailableAgain() {
        String state = jdbc.queryForObject("""
                SELECT s.state FROM scooters s JOIN maintenance_tickets t ON t.scooter_code = s.code WHERE t.id = ?
                """, String.class, ticketId);
        assertThat(state).isEqualTo(ScooterState.AVAILABLE.name());
    }

    /** A missing scooter (HE-205): no courier sees it until an operator reactivates it, if found, or retires it. */
    @Then("the scooter of the ticket is inactive")
    public void theScooterOfTheTicketIsInactive() {
        String state = jdbc.queryForObject("""
                SELECT s.state FROM scooters s JOIN maintenance_tickets t ON t.scooter_code = s.code WHERE t.id = ?
                """, String.class, ticketId);
        assertThat(state).isEqualTo(ScooterState.INACTIVE.name());
    }

    @Then("the ticket is marked as SLA breached")
    public void theTicketIsMarkedAsSlaBreached() {
        assertThat(closedAfterDeadline()).isTrue();
    }

    @Then("the ticket is not marked as SLA breached")
    public void theTicketIsNotMarkedAsSlaBreached() {
        assertThat(closedAfterDeadline()).isFalse();
    }

    @Given("the scooter of the ticket is a long range scooter")
    public void theScooterOfTheTicketIsALongRangeScooter() {
        jdbc.update(
                "UPDATE scooters SET type = 'LONG_RANGE'"
                        + " WHERE code = (SELECT scooter_code FROM maintenance_tickets WHERE id = ?)",
                ticketId);
    }

    @When("the logged-in user closes the ticket with damage {string}")
    public void theLoggedInUserClosesTheTicketWithDamage(String damage) {
        response = closeWithDamage(accounts.accessToken(), damage);
    }

    @When("the logged-in user closes the ticket again with damage {string}")
    public void theLoggedInUserClosesTheTicketAgainWithDamage(String damage) {
        response = closeWithDamage(accounts.accessToken(), damage);
    }

    /** The ticket of the scenario, for the steps of the charges (HE-205). */
    long ticketId() {
        return ticketId;
    }

    @Then("a charge of € {int} for the damage is recorded as {word}")
    public void aChargeOfTheDamageIsRecordedAs(int euros, String status) {
        assertThat(jdbc.queryForList("SELECT status FROM charges WHERE type = 'DAMAGE'", String.class))
                .containsExactly(status);
        assertThat(jdbc.queryForList("SELECT amount FROM charges WHERE type = 'DAMAGE'", BigDecimal.class))
                .singleElement()
                .satisfies(amount -> assertThat(amount).isEqualByComparingTo(BigDecimal.valueOf(euros)));
    }

    @Then("no damage charge is recorded")
    public void noDamageChargeIsRecorded() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM charges WHERE type = 'DAMAGE'", Long.class))
                .isZero();
    }

    @Then("the ticket records the damage as {word}")
    public void theTicketRecordsTheDamageAs(String damage) {
        assertThat(jdbc.queryForObject("SELECT damage FROM maintenance_tickets WHERE id = ?", String.class, ticketId))
                .isEqualTo(damage);
    }

    private ResponseSpec closeWithDamage(String token, String damage) {
        return client.patch()
                .uri("/api/v1/maintenance-tickets/{id}", ticketId)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"status": "RESOLVED", "damage": "%s"}
                        """.formatted(damage))
                .exchange();
    }

    private void assignInDatabase(String email) {
        jdbc.update(
                "UPDATE maintenance_tickets SET status = 'ASSIGNED', technician_id = ? WHERE id = ?",
                idOf(email),
                ticketId);
    }

    private boolean closedAfterDeadline() {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT resolved_at > due_at FROM maintenance_tickets WHERE id = ?", Boolean.class, ticketId));
    }

    private ResponseSpec close(String token) {
        return client.patch()
                .uri("/api/v1/maintenance-tickets/{id}", ticketId)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"status": "RESOLVED"}
                        """)
                .exchange();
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
