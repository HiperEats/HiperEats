package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.application.port.in.NewDeliveryOrder;
import pt.ua.hipereats.application.port.in.RecordDeliveryOrderUseCase;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/**
 * Steps of {@code HE-215_simulated_delivery_orders.feature}. The order generator is played by calling its
 * use case, as the MQTT adapter does (the adapter has its own tests); the orders a courier books are
 * loaded as data, and the bookings go through the REST API.
 */
public class DeliveryOrderSteps {

    /** No order has this id. */
    private static final long NO_ORDER = 999_999_999L;

    /** The status code (and rule) of each reason a booking for an order is refused. */
    private static final Map<String, Refusal> REFUSALS = Map.of(
            "the battery is not enough", new Refusal(HttpStatus.UNPROCESSABLE_CONTENT, "BR1"),
            "the address is outside the radius", new Refusal(HttpStatus.UNPROCESSABLE_CONTENT, "BR2"),
            "it needs a long-range scooter", new Refusal(HttpStatus.UNPROCESSABLE_CONTENT, "BR14"),
            "the order does not exist", new Refusal(HttpStatus.NOT_FOUND, null),
            "the order is for another store", new Refusal(HttpStatus.UNPROCESSABLE_CONTENT, null),
            "the order is already taken", new Refusal(HttpStatus.CONFLICT, null));

    private final RestTestClient client;
    private final SeeAvailableScootersSteps fleet;
    private final AccountSteps accounts;
    private final StartUseSteps startUse;
    private final RecordDeliveryOrderUseCase generator;
    private final Clock clock;
    private final FleetTestData data;
    private final JdbcClient jdbc;

    /** The store codes of the order generator in the feature, unique in the database. */
    private final Map<String, String> storeCodes = new HashMap<>();

    private long order;
    private ResponseSpec response;

    public DeliveryOrderSteps(
            RestTestClient client,
            SeeAvailableScootersSteps fleet,
            AccountSteps accounts,
            StartUseSteps startUse,
            RecordDeliveryOrderUseCase generator,
            Clock clock,
            DataSource dataSource) {
        this.client = client;
        this.fleet = fleet;
        this.accounts = accounts;
        this.startUse = startUse;
        this.generator = generator;
        this.clock = clock;
        this.data = new FleetTestData(dataSource);
        this.jdbc = JdbcClient.create(dataSource);
    }

    private String storeCode(String featureCode) {
        return storeCodes.computeIfAbsent(
                featureCode,
                c -> "G" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
    }

    @Given("store {string} is at {double}, {double} and the order generator calls it {string}")
    public void storeIsAt(String store, double latitude, double longitude, String featureCode) {
        long storeId = fleet.store(store);
        jdbc.sql("UPDATE stores SET latitude = :latitude, longitude = :longitude WHERE id = :id")
                .param("latitude", latitude)
                .param("longitude", longitude)
                .param("id", storeId)
                .update();
        // The generator names a store by the prefix of its scooter codes (docs/demo-data.md).
        data.addScooter(storeId, storeCode(featureCode) + "-01", ScooterType.STANDARD, ScooterState.INACTIVE);
    }

    private NewDeliveryOrder generated(String featureCode, String address, double latitude, double longitude) {
        return new NewDeliveryOrder(
                "ord-" + UUID.randomUUID(),
                storeCode(featureCode),
                address,
                new GeoPosition(latitude, longitude),
                clock.instant());
    }

    @When("the order generator sends an order for {string} to {string} at {double}, {double}")
    public void theGeneratorSendsAnOrder(String featureCode, String address, double latitude, double longitude) {
        generator.record(generated(featureCode, address, latitude, longitude));
    }

    @When("the order generator sends the same order for {string} twice")
    public void theGeneratorSendsTheSameOrderTwice(String featureCode) {
        NewDeliveryOrder sent = generated(featureCode, "Rua Direita 10, Aveiro", 40.6495, -8.6538);
        generator.record(sent);
        generator.record(sent);
    }

    @Given("an order of store {string} to {string} {bigdecimal} km away")
    public void anOrderOfStore(String store, String address, BigDecimal distanceKm) {
        order = data.addOrder(fleet.store(store), address, distanceKm, clock.instant());
    }

    private ResponseSpec post(String path, String token, Map<String, Object> body) {
        return client.post()
                .uri(path)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange();
    }

    @When("the courier starts a use of {string} for the order")
    public void theCourierStartsAUseForTheOrder(String code) {
        startUse.loadCourierShift();
        response = post(
                "/api/v1/bookings", accounts.accessToken(), Map.of("scooterCode", fleet.code(code), "orderId", order));
    }

    @When("the courier starts a use of {string} for the order, saying it is {bigdecimal} km away")
    public void theCourierStartsAUseSayingADistance(String code, BigDecimal distanceKm) {
        startUse.loadCourierShift();
        response = post(
                "/api/v1/bookings",
                accounts.accessToken(),
                Map.of("scooterCode", fleet.code(code), "orderId", order, "deliveryDistanceKm", distanceKm));
    }

    @When("the courier starts a use of {string} for an order that does not exist")
    public void theCourierStartsAUseForAnOrderThatDoesNotExist(String code) {
        order = NO_ORDER;
        theCourierStartsAUseForTheOrder(code);
    }

    @When("the courier reserves {string} for the order")
    public void theCourierReservesForTheOrder(String code) {
        startUse.loadCourierShift();
        response = post(
                "/api/v1/bookings/reservations",
                accounts.accessToken(),
                Map.of("scooterCode", fleet.code(code), "orderId", order));
    }

    @Given("the other courier reserved {string} for the order")
    public void theOtherCourierReservedForTheOrder(String code) {
        post(
                        "/api/v1/bookings/reservations",
                        startUse.otherCourierToken(),
                        Map.of("scooterCode", fleet.code(code), "orderId", order))
                .expectStatus()
                .isCreated();
    }

    @Then("^the booking (is accepted|is refused because .+)$")
    public void theBooking(String result) {
        if (result.equals("is accepted")) {
            response.expectStatus().isCreated().expectHeader().exists("Location");
            return;
        }
        String prefix = "is refused because ";
        Refusal refusal = REFUSALS.get(result.substring(prefix.length()));
        if (refusal == null) {
            throw new IllegalArgumentException("Unknown result: " + result);
        }
        var body = response.expectStatus()
                .isEqualTo(refusal.status())
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody();
        if (refusal.rule() != null) {
            body.jsonPath("$.rule").isEqualTo(refusal.rule());
        }
    }

    @Then("the booking is for {string} {bigdecimal} km away")
    public void theBookingIsFor(String address, BigDecimal distanceKm) {
        response.expectBody()
                .jsonPath("$.deliveryAddress")
                .isEqualTo(address)
                .jsonPath("$.deliveryDistanceKm")
                .isEqualTo(distanceKm.doubleValue());
    }

    private List<Map<String, Object>> openOrders() {
        return client.get()
                .uri("/api/v1/orders?open=true")
                .header("Authorization", "Bearer " + accounts.accessToken())
                .exchange()
                .expectStatus()
                .isOk()
                .returnResult(new ParameterizedTypeReference<List<Map<String, Object>>>() {})
                .getResponseBody();
    }

    @Then("the courier sees an open order to {string} {bigdecimal} km away")
    public void theCourierSeesAnOpenOrder(String address, BigDecimal distanceKm) {
        assertThat(openOrders()).singleElement().satisfies(listed -> {
            assertThat(listed.get("deliveryAddress")).isEqualTo(address);
            assertThat(new BigDecimal(listed.get("deliveryDistanceKm").toString()))
                    .isEqualByComparingTo(distanceKm);
        });
    }

    @Then("the courier sees {int} open order(s)")
    public void theCourierSeesOpenOrders(int count) {
        assertThat(openOrders()).hasSize(count);
    }

    private record Refusal(HttpStatus status, String rule) {}
}
