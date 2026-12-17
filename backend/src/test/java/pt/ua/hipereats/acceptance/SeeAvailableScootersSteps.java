package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * Steps of {@code HE-31_see_available_scooters.feature}.
 *
 * <p>All scenarios share one database, so the stores and scooter codes of a feature ("Aveiro",
 * "AV-01") are names local to the scenario: each one maps to a new store and a unique code. The
 * battery comes from a telemetry reading, as the simulator would report it.
 *
 * <p>The courier's account says which store the courier works at (HE-35); the request does not send
 * a store. The courier's token is a real Keycloak token.
 */
public class SeeAvailableScootersSteps {

    private final RestTestClient client;
    private final FleetTestData data;
    private final RecordTelemetryUseCase telemetry;
    private final Clock clock;
    /** Who is logged in: the steps send that user's token. */
    private final AccountSteps accounts;

    private final Map<String, Long> stores = new HashMap<>();
    private final Map<String, String> codes = new HashMap<>();
    private String courierStore;
    private List<Map<String, Object>> listed;

    public SeeAvailableScootersSteps(
            RestTestClient client,
            DataSource dataSource,
            RecordTelemetryUseCase telemetry,
            Clock clock,
            AccountSteps accounts) {
        this.client = client;
        this.data = new FleetTestData(dataSource);
        this.telemetry = telemetry;
        this.clock = clock;
        this.accounts = accounts;
    }

    /** A scooter type as the features write it: "standard", "long-range" or "long range". */
    @ParameterType("standard|long-range|long range")
    public ScooterType scooterType(String type) {
        return type.equals("standard") ? ScooterType.STANDARD : ScooterType.LONG_RANGE;
    }

    /** The id of a store of the scenario, by its name in the feature (shared with HE-61). */
    long store(String name) {
        return stores.computeIfAbsent(name, n -> data.createStore(10));
    }

    /** The unique code of a scooter of the scenario, by its code in the feature (shared with HE-61). */
    String code(String featureCode) {
        return codes.computeIfAbsent(featureCode, c -> FleetTestData.uniqueCode());
    }

    private void putScooter(String store, ScooterType type, String featureCode, int battery, ScooterState state) {
        String code = code(featureCode);
        data.addScooter(store(store), code, type, state);
        telemetry.record(new TelemetryReading(code, OffsetDateTime.now(clock), battery, 40.6405, -8.6538, true, null));
    }

    /** The name in the feature of the store the courier works at (HE-32). */
    String courierStoreName() {
        return courierStore;
    }

    @Given("a courier who works at store {string}")
    public void aCourierWhoWorksAtStore(String store) {
        store(store);
        courierStore = store;
    }

    /**
     * Shared by the courier features (HE-32, HE-33, HE-34, HE-38, HE-39). The courier's store is the
     * one named by "a courier who works at store ..." in this class: a step that names the courier's
     * store in another way (for example with a shift) must record it here too, or this step stops the
     * scenario instead of logging in a courier of a store nobody named.
     */
    @Given("the courier is logged in")
    public void theCourierIsLoggedIn() {
        if (courierStore == null) {
            throw new IllegalStateException("Say first at which store the courier works");
        }
        accounts.aCourierOfTheStoreIsLoggedIn(store(courierStore));
    }

    @Given("store {string} has an available {scooterType} scooter {string} with battery {int} %")
    public void storeHasAnAvailableScooter(String store, ScooterType type, String code, int battery) {
        putScooter(store, type, code, battery, ScooterState.AVAILABLE);
    }

    @Given("store {string} has a {scooterType} scooter {string} with battery {int} % that is {scooterState}")
    public void storeHasAScooterThatIs(String store, ScooterType type, String code, int battery, ScooterState state) {
        putScooter(store, type, code, battery, state);
    }

    @When("the courier asks for the available scooters for a delivery {bigdecimal} km away")
    public void theCourierAsksForTheAvailableScooters(BigDecimal distanceKm) {
        listed = client.get()
                .uri(
                        "/api/v1/scooters?available=true&orderId={order}",
                        // HE-215: the distance is the one of a delivery order of the courier's store.
                        data.addOrder(store(courierStore), "Rua Direita 10, Aveiro", distanceKm, clock.instant()))
                .header("Authorization", "Bearer " + accounts.accessToken())
                .exchange()
                .expectStatus()
                .isOk()
                .returnResult(new ParameterizedTypeReference<List<Map<String, Object>>>() {})
                .getResponseBody();
    }

    private List<Object> listedCodes() {
        return listed.stream().map(scooter -> scooter.get("code")).toList();
    }

    @Then("the list contains {string}")
    public void theListContains(String code) {
        assertThat(listedCodes()).contains(code(code));
    }

    @Then("the list does not contain {string}")
    public void theListDoesNotContain(String code) {
        assertThat(listedCodes()).doesNotContain(code(code));
    }

    @Then("scooter {string} is shown as {scooterType} with battery {int} %")
    public void scooterIsShownAs(String code, ScooterType type, int battery) {
        assertThat(listed)
                .filteredOn(scooter -> code(code).equals(scooter.get("code")))
                .singleElement()
                .satisfies(scooter -> {
                    assertThat(scooter.get("type")).isEqualTo(type.name());
                    assertThat(scooter.get("batteryPercent")).isEqualTo(battery);
                });
    }
}
