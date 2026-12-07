package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.List;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;

/**
 * Steps of {@code HE-61_see_fleet_state.feature}.
 *
 * <p>The stores and scooters are arranged by the steps of HE-31 ({@link SeeAvailableScootersSteps}),
 * which map the names of the feature ("Aveiro", "AV-01") to a new store and a unique code. All
 * scenarios share one database, so the fleet state lists other stores too: the steps only look at the
 * stores of the scenario.
 */
public class FleetStateSteps {

    private final RestTestClient client;
    private final AccountSteps accounts;
    private final SeeAvailableScootersSteps fleet;

    private ResponseSpec response;
    private List<Map<String, Object>> stores;

    public FleetStateSteps(RestTestClient client, AccountSteps accounts, SeeAvailableScootersSteps fleet) {
        this.client = client;
        this.accounts = accounts;
        this.fleet = fleet;
    }

    @When("the user opens the fleet state")
    public void theUserOpensTheFleetState() {
        response = client.get()
                .uri("/api/v1/stores/fleet-state")
                .header("Authorization", "Bearer " + accounts.accessToken())
                .exchange();
    }

    @Then("the fleet state request is {word}")
    public void theFleetStateRequestIs(String result) {
        switch (result) {
            case "allowed" -> response.expectStatus().isOk();
            case "forbidden" -> response.expectStatus().isEqualTo(HttpStatus.FORBIDDEN);
            default -> throw new IllegalArgumentException("Unknown result: " + result);
        }
    }

    private Map<String, Object> stateOf(String store) {
        if (stores == null) {
            stores = response.expectStatus()
                    .isOk()
                    .returnResult(new ParameterizedTypeReference<List<Map<String, Object>>>() {})
                    .getResponseBody();
        }
        long id = fleet.store(store);
        return stores.stream()
                .filter(s -> ((Number) s.get("storeId")).longValue() == id)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Store " + store + " is not in the fleet state"));
    }

    @SuppressWarnings("unchecked")
    @Then(
            "store {string} has {int} available, {int} in use, {int} maintenance, {int} reserved and {int} inactive scooters")
    public void storeHasScootersByState(
            String store, int available, int inUse, int maintenance, int reserved, int inactive) {
        Map<String, Object> byState = (Map<String, Object>) stateOf(store).get("scootersByState");
        assertThat(byState)
                .containsOnly(
                        Map.entry("AVAILABLE", available),
                        Map.entry("IN_USE", inUse),
                        Map.entry("MAINTENANCE", maintenance),
                        Map.entry("RESERVED", reserved),
                        Map.entry("INACTIVE", inactive));
    }

    @SuppressWarnings("unchecked")
    private List<Object> codesIn(String store, String list) {
        return ((List<Map<String, Object>>) stateOf(store).get(list))
                .stream().map(scooter -> scooter.get("code")).toList();
    }

    @Then("the scooters in maintenance of store {string} are {string}")
    public void theScootersInMaintenanceAre(String store, String code) {
        assertThat(codesIn(store, "inMaintenance")).containsExactly(fleet.code(code));
    }

    @Then("the low-battery list of store {string} contains {string}")
    public void theLowBatteryListContains(String store, String code) {
        assertThat(codesIn(store, "lowBattery")).contains(fleet.code(code));
    }

    @Then("the low-battery list of store {string} does not contain {string}")
    public void theLowBatteryListDoesNotContain(String store, String code) {
        assertThat(codesIn(store, "lowBattery")).doesNotContain(fleet.code(code));
    }
}
