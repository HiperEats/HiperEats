package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.application.port.out.StoreLocation;
import pt.ua.hipereats.application.port.out.StoreLocationRepository;
import pt.ua.hipereats.domain.fleet.GeoPosition;

/**
 * Steps of {@code HE-859_register_store.feature}. The stores are registered through the REST API by
 * the logged-in user of {@link AccountSteps}. The names of the feature are local to the scenario: each
 * gets a unique suffix, kept in the same case, so that a name differing only in case stays a clash.
 */
public class RegisterStoreSteps {

    private final RestTestClient client;
    private final AccountSteps accounts;
    private final StoreLocationRepository locations;

    /** The unique suffix of the names of this scenario. */
    private final String suffix = " " + FleetTestData.uniqueCode();

    /** The ids of the stores the scenario registered, by their name in the feature. */
    private final Map<String, Long> registered = new HashMap<>();

    private ResponseSpec response;
    private ResponseSpec scooterRegistration;

    public RegisterStoreSteps(RestTestClient client, AccountSteps accounts, StoreLocationRepository locations) {
        this.client = client;
        this.accounts = accounts;
        this.locations = locations;
    }

    private String nameOf(String featureName) {
        return featureName + suffix;
    }

    private ResponseSpec post(String uri, String token, Object body) {
        var request = client.post().uri(uri).contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            request = request.header("Authorization", "Bearer " + token);
        }
        return request.body(body).exchange();
    }

    private static Map<String, Object> store(
            String name, String address, double latitude, double longitude, int capacity) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("address", address);
        body.put("latitude", latitude);
        body.put("longitude", longitude);
        body.put("fleetCapacity", capacity);
        return body;
    }

    private ResponseSpec register(String featureName, String address, double latitude, double longitude, int capacity) {
        return post(
                "/api/v1/stores",
                accounts.accessToken(),
                store(nameOf(featureName), address, latitude, longitude, capacity));
    }

    /** Registers the store and keeps its id, from the Location of the answer. */
    private void registered(String featureName, String address, double latitude, double longitude, int capacity) {
        URI location = register(featureName, address, latitude, longitude, capacity)
                .expectStatus()
                .isCreated()
                .returnResult()
                .getResponseHeaders()
                .getLocation();
        assertThat(location).as("Location of the registered store").isNotNull();
        registered.put(featureName, Long.parseLong(location.getPath().replaceAll(".*/", "")));
    }

    @When("the operator registers the store {string} at {string}, located at {double}, {double}, with capacity {int}")
    public void theOperatorRegistersTheStore(
            String name, String address, double latitude, double longitude, int capacity) {
        response = register(name, address, latitude, longitude, capacity);
    }

    @Given("the operator registered the store {string} at {string}, located at {double}, {double}, with capacity {int}")
    public void theStoreIsRegisteredAt(String name, String address, double latitude, double longitude, int capacity) {
        registered(name, address, latitude, longitude, capacity);
    }

    @Given("the operator registered the store {string} with capacity {int}")
    public void theStoreIsRegistered(String name, int capacity) {
        registered(name, "Rua Direita 10, Aveiro", 40.6405, -8.6538, capacity);
    }

    @When("the operator registers the store {string} with no {word}")
    public void theOperatorRegistersTheStoreWithNo(String name, String field) {
        Map<String, Object> body = store(nameOf(name), "Rua Direita 10, Aveiro", 40.6405, -8.6538, 12);
        assertThat(body.remove(field)).as("field of the store: " + field).isNotNull();
        response = post("/api/v1/stores", accounts.accessToken(), body);
    }

    @When("the user registers the store {string}")
    public void theUserRegistersTheStore(String name) {
        accounts.lastResponse(register(name, "Rua Direita 10, Aveiro", 40.6405, -8.6538, 12));
    }

    @When("a client registers the store {string} without logging in")
    public void aClientRegistersTheStoreWithoutLoggingIn(String name) {
        accounts.lastResponse(
                post("/api/v1/stores", null, store(nameOf(name), "Rua Direita 10, Aveiro", 40.6405, -8.6538, 12)));
    }

    @Then("the store {string} is registered at {string}, located at {double}, {double}, with capacity {int}")
    public void theStoreIsRegisteredWith(String name, String address, double latitude, double longitude, int capacity) {
        URI location = response.expectStatus()
                .isCreated()
                .returnResult()
                .getResponseHeaders()
                .getLocation();
        assertThat(location).as("Location of the registered store").isNotNull();
        client.get()
                .uri(location.toString())
                .header("Authorization", "Bearer " + accounts.accessToken())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.name")
                .isEqualTo(nameOf(name))
                .jsonPath("$.address")
                .isEqualTo(address)
                .jsonPath("$.latitude")
                .isEqualTo(latitude)
                .jsonPath("$.longitude")
                .isEqualTo(longitude)
                .jsonPath("$.fleetCapacity")
                .isEqualTo(capacity);
    }

    @Then("the store {string} is among the stores of the platform")
    public void theStoreIsAmongTheStores(String name) {
        client.get()
                .uri("/api/v1/stores")
                .header("Authorization", "Bearer " + accounts.accessToken())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$[?(@.name == '%s')]".formatted(nameOf(name)))
                .exists();
    }

    @Then("the store registration is refused because the name is already in use")
    public void refusedBecauseTheNameIsInUse() {
        response.expectStatus()
                .isEqualTo(HttpStatus.CONFLICT)
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Then("the store registration is refused as invalid")
    public void refusedAsInvalid() {
        response.expectStatus().isBadRequest();
    }

    private ResponseSpec registerScooterAt(String store) {
        return post(
                "/api/v1/scooters",
                accounts.accessToken(),
                Map.of("code", FleetTestData.uniqueCode(), "type", "STANDARD", "storeId", registered.get(store)));
    }

    @When("the operator registers a/another standard scooter at store {string}")
    public void theOperatorRegistersAScooterAt(String store) {
        scooterRegistration = registerScooterAt(store);
    }

    @Then("the scooter is registered at store {string}")
    public void theScooterIsRegisteredAt(String store) {
        scooterRegistration
                .expectStatus()
                .isCreated()
                .expectBody()
                .jsonPath("$.storeId")
                .isEqualTo(registered.get(store));
    }

    @Then("the scooter is refused because store {string} is at its fleet capacity")
    public void theScooterIsRefusedAtCapacity(String store) {
        scooterRegistration
                .expectStatus()
                .isEqualTo(422)
                .expectBody()
                .jsonPath("$.rule")
                .isEqualTo("BR13");
    }

    @Then("the platform places store {string} at {double}, {double}")
    public void thePlatformPlacesTheStoreAt(String store, double latitude, double longitude) {
        assertThat(locations.findLocated())
                .filteredOn(located -> located.storeId() == registered.get(store))
                .singleElement()
                .extracting(StoreLocation::position)
                .isEqualTo(new GeoPosition(latitude, longitude));
    }
}
