package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * Steps of the scenario of {@code HE-36_deactivate_account.feature} that keeps the history: the past uses
 * of a courier are written to the database with fixed dates in the past, as the platform keeps them, and
 * read back through the usage report (HE-484) after the account is deactivated.
 */
public class UsageHistorySteps {

    /*
     * The store of the scenario has a name of its own, not the "Aveiro" the feature writes: other features
     * look their stores up by that name, and the stores of the scenarios stay in the shared database.
     */

    /** A month in the past, so that no other scenario puts uses of its own in the period. */
    private static final String FROM = "2025-03-01";

    private static final String TO = "2025-03-31";
    private static final Instant FIRST_USE = Instant.parse("2025-03-10T10:00:00Z");

    private final RestTestClient client;
    private final AccountSteps accounts;
    private final FleetTestData fleet;
    private final JdbcTemplate jdbc;
    private long storeId;

    public UsageHistorySteps(RestTestClient client, AccountSteps accounts, DataSource dataSource) {
        this.client = client;
        this.accounts = accounts;
        this.fleet = new FleetTestData(dataSource);
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Given("{string} has {int} past uses")
    public void hasPastUses(String email, int count) {
        long courierId = jdbc.queryForObject("SELECT id FROM user_accounts WHERE email = ?", Long.class, email);
        storeId = fleet.createStore("History " + UUID.randomUUID(), 10);
        String scooter = fleet.addScooter(storeId, ScooterState.AVAILABLE);
        fleet.addShift(courierId, FIRST_USE.minusSeconds(3600), FIRST_USE.plusSeconds(5L * 24 * 3600));
        long shiftId = jdbc.queryForObject(
                "SELECT id FROM shifts WHERE courier_id = ? ORDER BY id DESC LIMIT 1", Long.class, courierId);
        for (int i = 0; i < count; i++) {
            Instant start = FIRST_USE.plusSeconds(i * 24L * 3600);
            jdbc.update(
                    """
                    INSERT INTO bookings (courier_id, scooter_code, status, delivery_address, delivery_distance_km,
                                          shift_id, started_at, ended_at, overtime_charge)
                    VALUES (?, ?, 'ENDED', 'Rua do Teste', 1.0, ?, ?, ?, 0)
                    """, courierId, scooter, shiftId, Timestamp.from(start), Timestamp.from(start.plusSeconds(1800)));
        }
    }

    @Then("the usage history of store {string} still has the {int} uses of {string}")
    public void theUsageHistoryStillHasTheUses(String storeName, int uses, String email) {
        List<Map<String, Object>> stores = client.get()
                .uri("/api/v1/reports/usage?from={from}&to={to}", FROM, TO)
                .header("Authorization", "Bearer " + accounts.accessToken())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() {})
                .returnResult()
                .getResponseBody();
        assertThat(stores).isNotNull();
        Map<String, Object> store = stores.stream()
                .filter(s -> ((Number) s.get("storeId")).longValue() == storeId)
                .findFirst()
                .orElseThrow(() -> new AssertionError("The store " + storeName + " is not in the usage report"));
        assertThat(((Number) store.get("uses")).intValue())
                .as("uses of %s", email)
                .isEqualTo(uses);
    }
}
