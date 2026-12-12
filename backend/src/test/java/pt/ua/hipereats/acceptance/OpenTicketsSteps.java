package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.sql.Timestamp;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.TestAccounts;
import pt.ua.hipereats.TestClock;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * Steps of {@code HE-62_open_tickets_by_deadline.feature}. The scenarios name their scooters "A", "B",
 * ...; each is a scooter with a code of its own, because the database is shared by the whole run, and
 * only the tickets of these scooters are looked at.
 */
public class OpenTicketsSteps {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    private final RestTestClient client;
    private final AccountSteps accounts;
    private final TestAccounts testAccounts;
    private final TestClock clock;
    private final FleetTestData fleet;
    private final JdbcClient jdbc;

    /** The codes of the scooters, by the name the scenario gives them. */
    private final Map<String, String> codes = new LinkedHashMap<>();

    private final String storeName = "Store " + UUID.randomUUID();
    private Long storeId;

    private ResponseSpec response;
    private List<Listed> listed;

    public OpenTicketsSteps(
            RestTestClient client,
            AccountSteps accounts,
            TestAccounts testAccounts,
            TestClock clock,
            DataSource dataSource) {
        this.client = client;
        this.accounts = accounts;
        this.testAccounts = testAccounts;
        this.clock = clock;
        this.fleet = new FleetTestData(dataSource);
        this.jdbc = JdbcClient.create(dataSource);
    }

    private long store() {
        if (storeId == null) {
            storeId = fleet.createStore(storeName, 10);
        }
        return storeId;
    }

    private static Timestamp timestamp(TestClock clock, LocalTime time) {
        return Timestamp.from(clock.today().atTime(time).atZone(LISBON).toInstant());
    }

    @Given("an open ticket for the scooter {string} due at {time}")
    public void anOpenTicketDueAt(String scooter, LocalTime due) {
        String code = fleet.addScooter(store(), ScooterState.MAINTENANCE);
        codes.put(scooter, code);
        jdbc.sql("INSERT INTO maintenance_tickets (scooter_code, reason, status, opened_at, due_at)"
                        + " VALUES (:code, 'LOW_BATTERY', 'OPEN', :opened, :due)")
                .param("code", code)
                .param("opened", timestamp(clock, LocalTime.of(8, 0)))
                .param("due", timestamp(clock, due))
                .update();
    }

    @Given("the ticket of the scooter {string} is assigned to the technician {string}")
    public void theTicketIsAssignedToTheTechnician(String scooter, String name) {
        long technician = testAccounts
                .create("technician-" + UUID.randomUUID() + "@example.test", Role.TECHNICIAN, store())
                .id();
        jdbc.sql("UPDATE user_accounts SET name = :name WHERE id = :id")
                .param("name", name)
                .param("id", technician)
                .update();
        jdbc.sql("UPDATE maintenance_tickets SET status = 'ASSIGNED', technician_id = :technician"
                        + " WHERE scooter_code = :code")
                .param("technician", technician)
                .param("code", codes.get(scooter))
                .update();
    }

    @Given("the ticket of the scooter {string} is resolved")
    public void theTicketOfTheScooterIsResolved(String scooter) {
        jdbc.sql("UPDATE maintenance_tickets SET status = 'RESOLVED' WHERE scooter_code = :code")
                .param("code", codes.get(scooter))
                .update();
    }

    @When("the user opens the list of tickets")
    public void theUserOpensTheListOfTickets() {
        response = client.get()
                .uri("/api/v1/maintenance-tickets")
                .header("Authorization", "Bearer " + accounts.accessToken())
                .exchange();
        accounts.lastResponse(response);
    }

    @When("a client opens the list of tickets without logging in")
    public void aClientOpensTheListWithoutLoggingIn() {
        accounts.lastResponse(client.get().uri("/api/v1/maintenance-tickets").exchange());
    }

    /** The tickets of the scooters of the scenario, in the order of the answer (read only once). */
    private List<Listed> listed() {
        if (listed == null) {
            Listed[] all =
                    response.expectStatus().isOk().returnResult(Listed[].class).getResponseBody();
            listed = Arrays.stream(all)
                    .filter(ticket -> codes.containsValue(ticket.scooterCode()))
                    .toList();
        }
        return listed;
    }

    private Listed ticketOf(String scooter) {
        return listed().stream()
                .filter(ticket -> ticket.scooterCode().equals(codes.get(scooter)))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No ticket listed for the scooter " + scooter));
    }

    @Then("the tickets listed are of the scooters {string}, in this order")
    public void theTicketsListedAreOfTheScooters(String scooters) {
        assertThat(listed())
                .extracting(Listed::scooterCode)
                .containsExactlyElementsOf(
                        Arrays.stream(scooters.split(", ")).map(codes::get).toList());
    }

    @Then("the ticket of the scooter {string} is marked as {}")
    public void theTicketIsMarkedAs(String scooter, String mark) {
        assertThat(ticketOf(scooter).slaStatus())
                .isEqualTo(mark.replace(' ', '_').toUpperCase(Locale.ROOT));
    }

    @Then("the ticket of the scooter {string} shows its store, the reason {string} and the technician {string}")
    public void theTicketShows(String scooter, String reason, String technician) {
        Listed ticket = ticketOf(scooter);
        assertThat(ticket.storeName()).isEqualTo(storeName);
        assertThat(ticket.reason()).isEqualTo(reason);
        assertThat(ticket.technicianName()).isEqualTo(technician);
    }

    /** The fields of a listed ticket that the scenarios look at. */
    private record Listed(
            String scooterCode, String storeName, String reason, String slaStatus, String technicianName) {}
}
