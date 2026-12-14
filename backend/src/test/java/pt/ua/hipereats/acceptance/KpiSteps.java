package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.TestAccounts;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * Steps of {@code HE-484_see_business_kpis.feature}. The uses and tickets of the store are written to the
 * database with fixed dates in the past, as the platform keeps them; the KPIs are read through the REST API.
 * Each scenario has a store of its own, so the stores of other scenarios do not change its KPIs.
 */
public class KpiSteps {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final RestTestClient client;
    private final AccountSteps accounts;
    private final TestAccounts testAccounts;
    private final FleetTestData fleet;
    private final JdbcTemplate jdbc;

    private long storeId;
    private String scooterCode;
    private Long courierId;
    private Long shiftId;
    private ResponseSpec response;
    private Map<String, Object> kpisOfTheStore;

    public KpiSteps(RestTestClient client, AccountSteps accounts, TestAccounts testAccounts, DataSource dataSource) {
        this.client = client;
        this.accounts = accounts;
        this.testAccounts = testAccounts;
        this.fleet = new FleetTestData(dataSource);
        this.jdbc = new JdbcTemplate(dataSource);
    }

    /** A moment as the feature writes it, in Lisbon: "2026-11-02 10:00". */
    @ParameterType("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}")
    public Instant moment(String text) {
        return LocalDateTime.parse(text, DATE_TIME).atZone(LISBON).toInstant();
    }

    @ParameterType("\\d{4}-\\d{2}-\\d{2}")
    public LocalDate day(String text) {
        return LocalDate.parse(text);
    }

    @Given("a store for the KPIs with {int} scooters")
    public void aStoreForTheKpisWithScooters(int count) {
        storeId = fleet.createStore("KPIs " + UUID.randomUUID(), count);
        scooterCode = fleet.addScooter(storeId, ScooterState.AVAILABLE);
        for (int i = 1; i < count; i++) {
            fleet.addScooter(storeId, ScooterState.AVAILABLE);
        }
    }

    @Given("the store had a use from {moment} to {moment}")
    public void theStoreHadAUse(Instant startedAt, Instant endedAt) {
        addUse(scooterCode, startedAt, endedAt);
    }

    /** A third scooter of the store, retired after the use: it is no longer in the fleet of today. */
    @Given("a scooter of the store, retired since, had a use from {moment} to {moment}")
    public void aRetiredScooterHadAUse(Instant startedAt, Instant endedAt) {
        addUse(fleet.addScooter(storeId, ScooterState.RETIRED), startedAt, endedAt);
    }

    private void addUse(String scooter, Instant startedAt, Instant endedAt) {
        jdbc.update("""
                INSERT INTO bookings (courier_id, scooter_code, status, delivery_address, delivery_distance_km,
                                      shift_id, started_at, ended_at, overtime_charge)
                VALUES (?, ?, 'ENDED', 'Rua do Teste', 1.0, ?, ?, ?, 0)
                """, courier(), scooter, shiftOf(startedAt), Timestamp.from(startedAt), Timestamp.from(endedAt));
    }

    @Given("the store had a ticket opened at {moment}, due at {moment} and closed at {moment}")
    public void theStoreHadATicket(Instant openedAt, Instant dueAt, Instant resolvedAt) {
        jdbc.update("""
                INSERT INTO maintenance_tickets (scooter_code, reason, status, opened_at, due_at, resolved_at)
                VALUES (?, 'LOW_BATTERY', 'RESOLVED', ?, ?, ?)
                """, scooterCode, Timestamp.from(openedAt), Timestamp.from(dueAt), Timestamp.from(resolvedAt));
    }

    @When("the user asks for the KPIs from {day} to {day}")
    public void theUserAsksForTheKpis(LocalDate from, LocalDate to) {
        response = client.get()
                .uri("/api/v1/reports/usage?from={from}&to={to}", from, to)
                .header("Authorization", "Bearer " + accounts.accessToken())
                .exchange();
        accounts.lastResponse(response);
        kpisOfTheStore = null;
    }

    @Then("the store has {int} uses and {bigdecimal} uses per day")
    public void theStoreHasUses(int uses, BigDecimal perDay) {
        assertThat(((Number) kpis().get("uses")).intValue()).isEqualTo(uses);
        assertThat(decimal("usesPerDay")).isEqualByComparingTo(perDay);
    }

    @Then("the store has a utilization of {bigdecimal} %")
    public void theStoreHasAUtilizationOf(BigDecimal percent) {
        assertThat(decimal("utilizationPercent")).isEqualByComparingTo(percent);
    }

    @Then("the store has an SLA compliance of {bigdecimal} %")
    public void theStoreHasAnSlaComplianceOf(BigDecimal percent) {
        assertThat(decimal("slaCompliancePercent")).isEqualByComparingTo(percent);
    }

    @Then("the store has no SLA compliance, as no ticket was due")
    public void theStoreHasNoSlaCompliance() {
        assertThat(kpis()).containsEntry("slaCompliancePercent", null);
    }

    @Then("the store has an average time to repair of {int} minutes")
    public void theStoreHasAnAverageTimeToRepairOf(int minutes) {
        assertThat(((Number) kpis().get("averageTimeToRepairMinutes")).intValue())
                .isEqualTo(minutes);
    }

    private BigDecimal decimal(String field) {
        return new BigDecimal(kpis().get(field).toString());
    }

    /** The KPIs of the store of the scenario, from the response. */
    private Map<String, Object> kpis() {
        if (kpisOfTheStore == null) {
            List<Map<String, Object>> stores = response.expectStatus()
                    .isOk()
                    .expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() {})
                    .returnResult()
                    .getResponseBody();
            assertThat(stores).isNotNull();
            kpisOfTheStore = stores.stream()
                    .filter(store -> ((Number) store.get("storeId")).longValue() == storeId)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("The store " + storeId + " is not in the KPIs"));
        }
        return kpisOfTheStore;
    }

    /** The courier of the uses: a booking needs one, and a shift the use started in. */
    private long courier() {
        if (courierId == null) {
            courierId = testAccounts
                    .create("kpi-courier-" + UUID.randomUUID() + "@example.test", Role.COURIER, storeId)
                    .id();
        }
        return courierId;
    }

    private long shiftOf(Instant startedAt) {
        if (shiftId == null) {
            fleet.addShift(courier(), startedAt.minusSeconds(3600), startedAt.plusSeconds(3 * 24 * 3600));
            shiftId = jdbc.queryForObject(
                    "SELECT id FROM shifts WHERE courier_id = ? ORDER BY id DESC LIMIT 1", Long.class, courierId);
        }
        return shiftId;
    }
}
